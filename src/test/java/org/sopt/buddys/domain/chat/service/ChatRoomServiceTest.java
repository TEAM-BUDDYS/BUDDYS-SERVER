package org.sopt.buddys.domain.chat.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.groups.Tuple.tuple;

import java.time.LocalDateTime;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.sopt.buddys.domain.chat.code.ChatErrorCode;
import org.sopt.buddys.domain.chat.entity.ChatRoom;
import org.sopt.buddys.domain.chat.entity.ChatUserReport;
import org.sopt.buddys.domain.chat.repository.ChatRoomMemberRepository;
import org.sopt.buddys.domain.chat.repository.ChatRoomRepository;
import org.sopt.buddys.domain.chat.repository.ChatUserBlockRepository;
import org.sopt.buddys.domain.chat.repository.ChatUserReportRepository;
import org.sopt.buddys.domain.chat.service.result.ChatMessageListResult;
import org.sopt.buddys.domain.chat.service.result.ChatMessageListResult.ChatMessageResult;
import org.sopt.buddys.domain.chat.service.result.ChatRoomListResult;
import org.sopt.buddys.domain.chat.service.result.ChatRoomListResult.ChatRoomListItemResult;
import org.sopt.buddys.domain.chat.service.result.ChatRoomResult;
import org.sopt.buddys.domain.user.entity.AuthProvider;
import org.sopt.buddys.domain.user.entity.User;
import org.sopt.buddys.domain.user.repository.UserRepository;
import org.sopt.buddys.global.common.code.GlobalErrorCode;
import org.sopt.buddys.global.exception.BaseException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.test.context.ActiveProfiles;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@SpringBootTest
@ActiveProfiles("test")
@Testcontainers
class ChatRoomServiceTest {

    @Container
    @ServiceConnection
    static MySQLContainer<?> mysql = new MySQLContainer<>("mysql:8.0");

    @Autowired
    private ChatRoomService chatRoomService;

    @Autowired
    private ChatMessageService chatMessageService;

    @Autowired
    private ChatReadService chatReadService;

    @Autowired
    private ChatUserBlockService chatUserBlockService;

    @Autowired
    private ChatUserBlockRepository chatUserBlockRepository;

    @Autowired
    private ChatUserReportRepository chatUserReportRepository;

    @Autowired
    private ChatRoomRepository chatRoomRepository;

    @Autowired
    private ChatRoomMemberRepository chatRoomMemberRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void setUp() {
        cleanUp();
    }

    @AfterEach
    void tearDown() {
        cleanUp();
    }

    @DisplayName("채팅방 목록은 마지막 메시지가 최신인 순서로 정렬된다")
    @Test
    void getChatRooms_ordersByLatestMessageSentAtDesc() {
        // given
        User user = userRepository.save(createUser("user@test.com", "provider-user", "사용자"));
        User oldParticipant = userRepository.save(
                createUser("old@test.com", "provider-old", "오래된상대")
        );
        User latestParticipant = userRepository.save(
                createUser("latest@test.com", "provider-latest", "최신상대")
        );
        User noMessageParticipant = userRepository.save(
                createUser("no-message@test.com", "provider-no-message", "메시지없는상대")
        );

        ChatRoom oldChatRoom = chatRoomService.createOrGetChatRoom(
                user.getId(),
                oldParticipant.getId()
        ).chatRoom();
        ChatRoom latestChatRoom = chatRoomService.createOrGetChatRoom(
                user.getId(),
                latestParticipant.getId()
        ).chatRoom();
        ChatRoom noMessageChatRoom = chatRoomService.createOrGetChatRoom(
                user.getId(),
                noMessageParticipant.getId()
        ).chatRoom();
        updateChatRoomCreatedAt(
                noMessageChatRoom.getId(),
                LocalDateTime.of(2026, 7, 5, 12, 0)
        );

        insertMessage(
                oldChatRoom.getId(),
                oldParticipant.getId(),
                "먼저 온 메시지",
                LocalDateTime.of(2026, 7, 5, 10, 0)
        );
        insertMessage(
                latestChatRoom.getId(),
                latestParticipant.getId(),
                "가장 최근 메시지",
                LocalDateTime.of(2026, 7, 5, 11, 0)
        );
        insertMessage(
                latestChatRoom.getId(),
                latestParticipant.getId(),
                "나중에 저장됐지만 더 과거인 메시지",
                LocalDateTime.of(2026, 7, 5, 9, 0)
        );

        // when
        ChatRoomListResult result = chatRoomService.getChatRooms(user.getId(), 0, 20);

        // then
        assertThat(result.chatRooms())
                .extracting(ChatRoomListItemResult::chatRoomId)
                .containsExactly(noMessageChatRoom.getId(), latestChatRoom.getId(), oldChatRoom.getId());
        assertThat(result.chatRooms().get(0).lastMessage()).isNull();
        assertThat(result.chatRooms().get(1).lastMessage()).isEqualTo("가장 최근 메시지");
    }

    @DisplayName("읽지 않은 메시지 수는 마지막으로 읽은 메시지 이후 상대방이 보낸 메시지만 계산한다")
    @Test
    void getChatRooms_countsUnreadMessagesSentByParticipantAfterLastReadMessageId() {
        // given
        User user = userRepository.save(createUser("user@test.com", "provider-user", "사용자"));
        User participant = userRepository.save(
                createUser("participant@test.com", "provider-participant", "상대방")
        );
        ChatRoom chatRoom = chatRoomService.createOrGetChatRoom(
                user.getId(),
                participant.getId()
        ).chatRoom();
        Long lastReadMessageId = insertMessage(
                chatRoom.getId(),
                participant.getId(),
                "이미 읽은 상대방 메시지",
                LocalDateTime.of(2026, 7, 5, 10, 0)
        );
        updateLastReadMessageId(chatRoom.getId(), user.getId(), lastReadMessageId);
        insertMessage(
                chatRoom.getId(),
                participant.getId(),
                "읽지 않은 상대방 메시지",
                LocalDateTime.of(2026, 7, 5, 11, 0)
        );
        insertMessage(
                chatRoom.getId(),
                user.getId(),
                "내가 보낸 메시지",
                LocalDateTime.of(2026, 7, 5, 11, 30)
        );

        // when
        ChatRoomListResult result = chatRoomService.getChatRooms(user.getId(), 0, 20);

        // then
        assertThat(result.chatRooms()).hasSize(1);
        assertThat(result.chatRooms().get(0).unreadMessageCount()).isEqualTo(1);
    }

    @DisplayName("마지막 읽음 메시지는 같은 채팅방의 메시지만 저장할 수 있다")
    @Test
    void updateLastReadMessageId_withMessageInOtherChatRoom_fails() {
        // given
        User user = userRepository.save(createUser("user@test.com", "provider-user", "사용자"));
        User firstParticipant = userRepository.save(
                createUser("first@test.com", "provider-first", "첫번째상대")
        );
        User secondParticipant = userRepository.save(
                createUser("second@test.com", "provider-second", "두번째상대")
        );
        ChatRoom firstChatRoom = chatRoomService.createOrGetChatRoom(
                user.getId(),
                firstParticipant.getId()
        ).chatRoom();
        ChatRoom secondChatRoom = chatRoomService.createOrGetChatRoom(
                user.getId(),
                secondParticipant.getId()
        ).chatRoom();
        Long otherChatRoomMessageId = insertMessage(
                secondChatRoom.getId(),
                secondParticipant.getId(),
                "다른 채팅방 메시지",
                LocalDateTime.of(2026, 7, 5, 12, 0)
        );

        // when, then
        assertThatThrownBy(() ->
                updateLastReadMessageId(firstChatRoom.getId(), user.getId(), otherChatRoomMessageId)
        ).isInstanceOf(DataIntegrityViolationException.class);
    }

    @DisplayName("채팅방을 새로 생성한 요청에서만 신규 채팅방으로 응답한다")
    @Test
    void createOrGetChatRoom_returnsNewRoomOnlyWhenCreated() {
        // given
        User user = userRepository.save(createUser("user@test.com", "provider-user", "사용자"));
        User participant = userRepository.save(
                createUser("participant@test.com", "provider-participant", "상대방")
        );

        // when
        ChatRoomResult created = chatRoomService.createOrGetChatRoom(user.getId(), participant.getId());
        ChatRoomResult requestedAgain = chatRoomService.createOrGetChatRoom(user.getId(), participant.getId());
        ChatRoomResult requestedByParticipant =
                chatRoomService.createOrGetChatRoom(participant.getId(), user.getId());
        ChatRoomResult detail = chatRoomService.getChatRoom(user.getId(), created.chatRoom().getId());

        // then
        assertThat(created.newRoom()).isTrue();
        assertThat(requestedAgain.newRoom()).isFalse();
        assertThat(requestedByParticipant.newRoom()).isFalse();
        assertThat(detail.newRoom()).isFalse();
    }

    @DisplayName("내가 참여한 채팅방을 조회하면 채팅방과 상대방 정보를 반환한다")
    @Test
    void getChatRoom_joinedChatRoom_returnsChatRoomDetail() {
        // given
        User user = userRepository.save(createUser("user@test.com", "provider-user", "사용자"));
        User participant = userRepository.save(
                createUser("participant@test.com", "provider-participant", "상대방")
        );
        ChatRoom chatRoom = chatRoomService.createOrGetChatRoom(
                user.getId(),
                participant.getId()
        ).chatRoom();

        // when
        ChatRoomResult result = chatRoomService.getChatRoom(user.getId(), chatRoom.getId());

        // then
        assertThat(result.chatRoom().getId()).isEqualTo(chatRoom.getId());
        assertThat(result.participant().getId()).isEqualTo(participant.getId());
        assertThat(result.participant().getNickname()).isEqualTo(participant.getNickname());
        assertThat(result.canSendMessage()).isTrue();
    }

    @DisplayName("내가 상대방을 차단했으면 채팅방 상세 조회 시 메시지를 보낼 수 없다고 응답한다")
    @Test
    void getChatRoom_blockedByMe_returnsCanSendMessageFalse() {
        // given
        User user = userRepository.save(createUser("user@test.com", "provider-user", "사용자"));
        User participant = userRepository.save(
                createUser("participant@test.com", "provider-participant", "상대방")
        );
        ChatRoom chatRoom = chatRoomService.createOrGetChatRoom(
                user.getId(),
                participant.getId()
        ).chatRoom();
        chatUserBlockService.blockChatPartner(user.getId(), chatRoom.getId());

        // when
        ChatRoomResult result = chatRoomService.getChatRoom(user.getId(), chatRoom.getId());

        // then
        assertThat(result.canSendMessage()).isFalse();
    }

    @DisplayName("상대방이 나를 차단했어도 채팅방 상세 조회 시 메시지를 보낼 수 있다고 응답한다")
    @Test
    void getChatRoom_blockedByPartner_returnsCanSendMessageTrue() {
        // given
        User user = userRepository.save(createUser("user@test.com", "provider-user", "사용자"));
        User participant = userRepository.save(
                createUser("participant@test.com", "provider-participant", "상대방")
        );
        ChatRoom chatRoom = chatRoomService.createOrGetChatRoom(
                user.getId(),
                participant.getId()
        ).chatRoom();
        chatUserBlockService.blockChatPartner(participant.getId(), chatRoom.getId());

        // when
        ChatRoomResult result = chatRoomService.getChatRoom(user.getId(), chatRoom.getId());

        // then
        assertThat(result.canSendMessage()).isTrue();
    }

    @DisplayName("내가 상대방을 신고했으면 채팅방 상세 조회 시 메시지를 보낼 수 없다고 응답한다")
    @Test
    void getChatRoom_reportedByMe_returnsCanSendMessageFalse() {
        // given
        User user = userRepository.save(createUser("user@test.com", "provider-user", "사용자"));
        User participant = userRepository.save(
                createUser("participant@test.com", "provider-participant", "상대방")
        );
        ChatRoom chatRoom = chatRoomService.createOrGetChatRoom(
                user.getId(),
                participant.getId()
        ).chatRoom();
        chatUserReportRepository.save(new ChatUserReport(chatRoom, user, participant, "부적절한 언행"));

        // when
        ChatRoomResult result = chatRoomService.getChatRoom(user.getId(), chatRoom.getId());

        // then
        assertThat(result.canSendMessage()).isFalse();
    }

    @DisplayName("상대방이 나를 신고했어도 채팅방 상세 조회 시 메시지를 보낼 수 있다고 응답한다")
    @Test
    void getChatRoom_reportedByPartner_returnsCanSendMessageTrue() {
        // given
        User user = userRepository.save(createUser("user@test.com", "provider-user", "사용자"));
        User participant = userRepository.save(
                createUser("participant@test.com", "provider-participant", "상대방")
        );
        ChatRoom chatRoom = chatRoomService.createOrGetChatRoom(
                user.getId(),
                participant.getId()
        ).chatRoom();
        chatUserReportRepository.save(new ChatUserReport(chatRoom, participant, user, "부적절한 언행"));

        // when
        ChatRoomResult result = chatRoomService.getChatRoom(user.getId(), chatRoom.getId());

        // then
        assertThat(result.canSendMessage()).isTrue();
    }

    @DisplayName("양측이 주고받은 메시지가 20개 미만이면 코스 기록이 불가능하다")
    @Test
    void getChatRoom_lessThanTwentyMessages_returnsCanRecordCourseFalse() {
        // given
        User user = userRepository.save(createUser("user@test.com", "provider-user", "사용자"));
        User participant = userRepository.save(
                createUser("participant@test.com", "provider-participant", "상대방")
        );
        ChatRoom chatRoom = chatRoomService.createOrGetChatRoom(
                user.getId(),
                participant.getId()
        ).chatRoom();
        insertExchangedMessages(chatRoom.getId(), user.getId(), participant.getId(), 19);

        // when
        ChatRoomResult result = chatRoomService.getChatRoom(user.getId(), chatRoom.getId());

        // then
        assertThat(result.canRecordCourse()).isFalse();
    }

    @DisplayName("양측이 주고받은 메시지가 20개 이상이면 코스 기록이 가능하다")
    @Test
    void getChatRoom_twentyMessages_returnsCanRecordCourseTrue() {
        // given
        User user = userRepository.save(createUser("user@test.com", "provider-user", "사용자"));
        User participant = userRepository.save(
                createUser("participant@test.com", "provider-participant", "상대방")
        );
        ChatRoom chatRoom = chatRoomService.createOrGetChatRoom(
                user.getId(),
                participant.getId()
        ).chatRoom();
        insertExchangedMessages(chatRoom.getId(), user.getId(), participant.getId(), 20);

        // when
        ChatRoomResult userResult = chatRoomService.getChatRoom(user.getId(), chatRoom.getId());
        ChatRoomResult participantResult =
                chatRoomService.getChatRoom(participant.getId(), chatRoom.getId());

        // then
        assertThat(userResult.canRecordCourse()).isTrue();
        assertThat(participantResult.canRecordCourse()).isTrue();
    }

    @DisplayName("다른 채팅방의 메시지는 코스 기록 가능 여부 계산에 포함되지 않는다")
    @Test
    void getChatRoom_messagesInOtherChatRoom_areNotCounted() {
        // given
        User user = userRepository.save(createUser("user@test.com", "provider-user", "사용자"));
        User participant = userRepository.save(
                createUser("participant@test.com", "provider-participant", "상대방")
        );
        User otherParticipant = userRepository.save(
                createUser("other@test.com", "provider-other", "다른상대방")
        );
        ChatRoom chatRoom = chatRoomService.createOrGetChatRoom(
                user.getId(),
                participant.getId()
        ).chatRoom();
        ChatRoom otherChatRoom = chatRoomService.createOrGetChatRoom(
                user.getId(),
                otherParticipant.getId()
        ).chatRoom();
        insertExchangedMessages(chatRoom.getId(), user.getId(), participant.getId(), 19);
        insertExchangedMessages(otherChatRoom.getId(), user.getId(), otherParticipant.getId(), 20);

        // when
        ChatRoomResult result = chatRoomService.getChatRoom(user.getId(), chatRoom.getId());

        // then
        assertThat(result.canRecordCourse()).isFalse();
    }

    @DisplayName("존재하지 않는 채팅방을 조회하면 CHAT-E002 예외가 발생한다")
    @Test
    void getChatRoom_notFoundChatRoom_throwsChatRoomNotFound() {
        // given
        User user = userRepository.save(createUser("user@test.com", "provider-user", "사용자"));
        Long notFoundChatRoomId = 1L;

        // when, then
        assertThatThrownBy(() -> chatRoomService.getChatRoom(user.getId(), notFoundChatRoomId))
                .isInstanceOfSatisfying(BaseException.class, exception ->
                        assertThat(exception.getErrorCode()).isEqualTo(ChatErrorCode.CHAT_ROOM_NOT_FOUND)
                );
    }

    @DisplayName("존재하지만 내가 참여하지 않은 채팅방을 조회하면 GLB-E003 예외가 발생한다")
    @Test
    void getChatRoom_notJoinedChatRoom_throwsForbidden() {
        // given
        User user = userRepository.save(createUser("user@test.com", "provider-user", "사용자"));
        User otherUser = userRepository.save(
                createUser("other@test.com", "provider-other", "다른사용자")
        );
        User participant = userRepository.save(
                createUser("participant@test.com", "provider-participant", "상대방")
        );
        ChatRoom chatRoom = chatRoomService.createOrGetChatRoom(
                otherUser.getId(),
                participant.getId()
        ).chatRoom();

        // when, then
        assertThatThrownBy(() -> chatRoomService.getChatRoom(user.getId(), chatRoom.getId()))
                .isInstanceOfSatisfying(BaseException.class, exception ->
                        assertThat(exception.getErrorCode()).isEqualTo(GlobalErrorCode.FORBIDDEN)
                );
    }

    @DisplayName("채팅 메시지 목록은 전송 시각 최신순, 같은 시각이면 메시지 ID 최신순으로 조회된다")
    @Test
    void getMessages_ordersByCreatedAtDescAndIdDesc() {
        // given
        User user = userRepository.save(createUser("user@test.com", "provider-user", "사용자"));
        User participant = userRepository.save(
                createUser("participant@test.com", "provider-participant", "상대방")
        );
        ChatRoom chatRoom = chatRoomService.createOrGetChatRoom(
                user.getId(),
                participant.getId()
        ).chatRoom();

        Long oldestMessageId = insertMessage(
                chatRoom.getId(),
                participant.getId(),
                "가장 오래된 메시지",
                LocalDateTime.of(2026, 7, 7, 10, 0)
        );
        Long sameTimeEarlierMessageId = insertMessage(
                chatRoom.getId(),
                participant.getId(),
                "같은 시각 먼저 저장된 메시지",
                LocalDateTime.of(2026, 7, 7, 11, 0)
        );
        Long sameTimeLaterMessageId = insertMessage(
                chatRoom.getId(),
                participant.getId(),
                "같은 시각 나중에 저장된 메시지",
                LocalDateTime.of(2026, 7, 7, 11, 0)
        );

        // when
        ChatMessageListResult result = chatMessageService.getMessages(
                user.getId(),
                chatRoom.getId(),
                null,
                null,
                10
        );

        // then
        assertThat(result.messages())
                .extracting(message -> message.message().getId())
                .containsExactly(sameTimeLaterMessageId, sameTimeEarlierMessageId, oldestMessageId);
    }

    @DisplayName("커서 다음 페이지 조회 시 커서 메시지는 제외하고 이전 메시지부터 조회한다")
    @Test
    void getMessages_withCursor_excludesCursorMessage() {
        // given
        User user = userRepository.save(createUser("user@test.com", "provider-user", "사용자"));
        User participant = userRepository.save(
                createUser("participant@test.com", "provider-participant", "상대방")
        );
        ChatRoom chatRoom = chatRoomService.createOrGetChatRoom(
                user.getId(),
                participant.getId()
        ).chatRoom();

        Long oldestMessageId = insertMessage(
                chatRoom.getId(),
                participant.getId(),
                "첫 번째 메시지",
                LocalDateTime.of(2026, 7, 7, 10, 0)
        );
        Long cursorMessageId = insertMessage(
                chatRoom.getId(),
                participant.getId(),
                "커서가 될 메시지",
                LocalDateTime.of(2026, 7, 7, 11, 0)
        );
        Long latestMessageId = insertMessage(
                chatRoom.getId(),
                participant.getId(),
                "가장 최신 메시지",
                LocalDateTime.of(2026, 7, 7, 12, 0)
        );

        // when
        ChatMessageListResult firstPage = chatMessageService.getMessages(
                user.getId(),
                chatRoom.getId(),
                null,
                null,
                2
        );

        // then
        assertThat(firstPage.hasNext()).isTrue();
        assertThat(firstPage.nextCursorMessageId()).isEqualTo(cursorMessageId);
        assertThat(firstPage.messages())
                .extracting(message -> message.message().getId())
                .containsExactly(latestMessageId, cursorMessageId);

        // when
        ChatMessageListResult secondPage = chatMessageService.getMessages(
                user.getId(),
                chatRoom.getId(),
                firstPage.nextCursorSentAt(),
                firstPage.nextCursorMessageId(),
                2
        );

        // then
        assertThat(secondPage.messages())
                .extracting(message -> message.message().getId())
                .containsExactly(oldestMessageId);
    }

    @DisplayName("내가 보낸 메시지는 mine이 true이고 상대방이 보낸 메시지는 false이다")
    @Test
    void getMessages_marksMineBySender() {
        // given
        User user = userRepository.save(createUser("user@test.com", "provider-user", "사용자"));
        User participant = userRepository.save(
                createUser("participant@test.com", "provider-participant", "상대방")
        );
        ChatRoom chatRoom = chatRoomService.createOrGetChatRoom(
                user.getId(),
                participant.getId()
        ).chatRoom();

        insertMessage(
                chatRoom.getId(),
                participant.getId(),
                "상대방 메시지",
                LocalDateTime.of(2026, 7, 7, 10, 0)
        );
        insertMessage(
                chatRoom.getId(),
                user.getId(),
                "내 메시지",
                LocalDateTime.of(2026, 7, 7, 11, 0)
        );

        // when
        ChatMessageListResult result = chatMessageService.getMessages(
                user.getId(),
                chatRoom.getId(),
                null,
                null,
                10
        );

        // then
        assertThat(result.messages())
                .extracting(
                        message -> message.message().getMessage(),
                        ChatMessageResult::mine
                )
                .containsExactly(
                        tuple("내 메시지", true),
                        tuple("상대방 메시지", false)
                );
    }

    @DisplayName("내 메시지는 상대방의 마지막 읽음 메시지 기준으로 읽음 여부를 계산한다")
    @Test
    void getMessages_marksReadByParticipantForMyMessages() {
        // given
        User user = userRepository.save(createUser("user@test.com", "provider-user", "사용자"));
        User participant = userRepository.save(
                createUser("participant@test.com", "provider-participant", "상대방")
        );
        ChatRoom chatRoom = chatRoomService.createOrGetChatRoom(
                user.getId(),
                participant.getId()
        ).chatRoom();

        Long readMessageId = insertMessage(
                chatRoom.getId(),
                user.getId(),
                "상대방이 읽은 내 메시지",
                LocalDateTime.of(2026, 7, 7, 10, 0)
        );
        insertMessage(
                chatRoom.getId(),
                participant.getId(),
                "상대방 메시지",
                LocalDateTime.of(2026, 7, 7, 11, 0)
        );
        insertMessage(
                chatRoom.getId(),
                user.getId(),
                "상대방이 아직 안 읽은 내 메시지",
                LocalDateTime.of(2026, 7, 7, 12, 0)
        );
        updateLastReadMessageId(chatRoom.getId(), participant.getId(), readMessageId);

        // when
        ChatMessageListResult result = chatMessageService.getMessages(
                user.getId(),
                chatRoom.getId(),
                null,
                null,
                10
        );

        // then
        assertThat(result.messages())
                .extracting(
                        message -> message.message().getMessage(),
                        ChatMessageResult::mine,
                        ChatMessageResult::read
                )
                .containsExactly(
                        tuple("상대방이 아직 안 읽은 내 메시지", true, false),
                        tuple("상대방 메시지", false, false),
                        tuple("상대방이 읽은 내 메시지", true, true)
                );
    }

    @DisplayName("상대방이 읽음 처리하면 내 메시지는 읽음 상태로 조회된다")
    @Test
    void getMessages_afterParticipantMarksAsRead_marksReadByParticipant() {
        // given
        User user = userRepository.save(createUser("user@test.com", "provider-user", "사용자"));
        User participant = userRepository.save(
                createUser("participant@test.com", "provider-participant", "상대방")
        );
        ChatRoom chatRoom = chatRoomService.createOrGetChatRoom(
                user.getId(),
                participant.getId()
        ).chatRoom();
        Long messageId = insertMessage(
                chatRoom.getId(),
                user.getId(),
                "상대방이 읽을 내 메시지",
                LocalDateTime.of(2026, 7, 8, 10, 0)
        );

        // when
        chatReadService.markAsRead(participant.getId(), chatRoom.getId(), messageId);
        ChatMessageListResult result = chatMessageService.getMessages(
                user.getId(),
                chatRoom.getId(),
                null,
                null,
                10
        );

        // then
        assertThat(result.messages())
                .extracting(
                        message -> message.message().getId(),
                        ChatMessageResult::mine,
                        ChatMessageResult::read
                )
                .containsExactly(tuple(messageId, true, true));
    }

    @DisplayName("내가 읽음 처리하면 상대방 메시지도 읽음 상태로 조회된다")
    @Test
    void getMessages_afterMeMarksAsRead_marksParticipantMessageAsRead() {
        // given
        User user = userRepository.save(createUser("user@test.com", "provider-user", "사용자"));
        User participant = userRepository.save(
                createUser("participant@test.com", "provider-participant", "상대방")
        );
        ChatRoom chatRoom = chatRoomService.createOrGetChatRoom(
                user.getId(),
                participant.getId()
        ).chatRoom();
        Long messageId = insertMessage(
                chatRoom.getId(),
                participant.getId(),
                "내가 읽을 상대방 메시지",
                LocalDateTime.of(2026, 7, 8, 11, 0)
        );

        // when
        chatReadService.markAsRead(user.getId(), chatRoom.getId(), messageId);
        ChatMessageListResult result = chatMessageService.getMessages(
                user.getId(),
                chatRoom.getId(),
                null,
                null,
                10
        );

        // then
        assertThat(result.messages())
                .extracting(
                        message -> message.message().getId(),
                        ChatMessageResult::mine,
                        ChatMessageResult::read
                )
                .containsExactly(tuple(messageId, false, true));
    }

    @DisplayName("내가 상대방을 차단했으면 차단 이후 상대방이 보낸 메시지는 메시지 목록에서 제외된다")
    @Test
    void getMessages_blockedPartner_excludesPartnerMessagesAfterBlock() {
        // given
        User user = userRepository.save(createUser("user@test.com", "provider-user", "사용자"));
        User participant = userRepository.save(
                createUser("participant@test.com", "provider-participant", "상대방")
        );
        ChatRoom chatRoom = chatRoomService.createOrGetChatRoom(
                user.getId(),
                participant.getId()
        ).chatRoom();
        Long beforeBlockMessageId = insertMessage(
                chatRoom.getId(),
                participant.getId(),
                "차단 전 상대방 메시지",
                LocalDateTime.of(2026, 7, 9, 10, 0)
        );
        Long myMessageId = insertMessage(
                chatRoom.getId(),
                user.getId(),
                "차단 전 내 메시지",
                LocalDateTime.of(2026, 7, 9, 10, 30)
        );
        insertBlock(user.getId(), participant.getId(), LocalDateTime.of(2026, 7, 9, 11, 0));
        insertMessage(
                chatRoom.getId(),
                participant.getId(),
                "차단 후 상대방 메시지",
                LocalDateTime.of(2026, 7, 9, 12, 0)
        );

        // when
        ChatMessageListResult result = chatMessageService.getMessages(
                user.getId(),
                chatRoom.getId(),
                null,
                null,
                20
        );

        // then
        assertThat(result.hasNext()).isFalse();
        assertThat(result.messages())
                .extracting(message -> message.message().getId())
                .containsExactly(myMessageId, beforeBlockMessageId);
    }

    @DisplayName("상대방이 나를 차단했어도 나는 상대방이 보낸 메시지를 모두 조회할 수 있다")
    @Test
    void getMessages_blockedByPartner_includesAllMessages() {
        // given
        User user = userRepository.save(createUser("user@test.com", "provider-user", "사용자"));
        User participant = userRepository.save(
                createUser("participant@test.com", "provider-participant", "상대방")
        );
        ChatRoom chatRoom = chatRoomService.createOrGetChatRoom(
                user.getId(),
                participant.getId()
        ).chatRoom();
        Long beforeBlockMessageId = insertMessage(
                chatRoom.getId(),
                participant.getId(),
                "차단 전 상대방 메시지",
                LocalDateTime.of(2026, 7, 9, 10, 0)
        );
        insertBlock(participant.getId(), user.getId(), LocalDateTime.of(2026, 7, 9, 11, 0));
        Long myMessageId = insertMessage(
                chatRoom.getId(),
                user.getId(),
                "차단당한 후 내 메시지",
                LocalDateTime.of(2026, 7, 9, 12, 0)
        );

        // when
        ChatMessageListResult result = chatMessageService.getMessages(
                user.getId(),
                chatRoom.getId(),
                null,
                null,
                20
        );

        // then
        assertThat(result.messages())
                .extracting(message -> message.message().getId())
                .containsExactly(myMessageId, beforeBlockMessageId);
    }

    @DisplayName("내가 상대방을 여러 번 신고했으면 첫 신고 이후 상대방이 보낸 메시지는 메시지 목록에서 제외된다")
    @Test
    void getMessages_reportedPartner_excludesPartnerMessagesAfterFirstReport() {
        // given
        User user = userRepository.save(createUser("user@test.com", "provider-user", "사용자"));
        User participant = userRepository.save(
                createUser("participant@test.com", "provider-participant", "상대방")
        );
        ChatRoom chatRoom = chatRoomService.createOrGetChatRoom(
                user.getId(),
                participant.getId()
        ).chatRoom();
        Long beforeReportMessageId = insertMessage(
                chatRoom.getId(),
                participant.getId(),
                "신고 전 상대방 메시지",
                LocalDateTime.of(2026, 7, 9, 10, 0)
        );
        insertReport(
                chatRoom.getId(),
                user.getId(),
                participant.getId(),
                LocalDateTime.of(2026, 7, 9, 11, 0)
        );
        insertMessage(
                chatRoom.getId(),
                participant.getId(),
                "첫 신고 후 상대방 메시지",
                LocalDateTime.of(2026, 7, 9, 12, 0)
        );
        insertReport(
                chatRoom.getId(),
                user.getId(),
                participant.getId(),
                LocalDateTime.of(2026, 7, 9, 13, 0)
        );

        // when
        ChatMessageListResult result = chatMessageService.getMessages(
                user.getId(),
                chatRoom.getId(),
                null,
                null,
                20
        );

        // then
        assertThat(result.messages())
                .extracting(message -> message.message().getId())
                .containsExactly(beforeReportMessageId);
    }

    @DisplayName("숨겨진 메시지가 페이지 사이에 있어도 커서 조회 시 보이는 메시지가 누락되지 않는다")
    @Test
    void getMessages_withHiddenMessagesBetweenPages_returnsVisibleMessagesWithoutGap() {
        // given
        User user = userRepository.save(createUser("user@test.com", "provider-user", "사용자"));
        User participant = userRepository.save(
                createUser("participant@test.com", "provider-participant", "상대방")
        );
        ChatRoom chatRoom = chatRoomService.createOrGetChatRoom(
                user.getId(),
                participant.getId()
        ).chatRoom();
        Long oldestMessageId = insertMessage(
                chatRoom.getId(),
                user.getId(),
                "가장 오래된 내 메시지",
                LocalDateTime.of(2026, 7, 9, 8, 0)
        );
        Long beforeBlockMessageId = insertMessage(
                chatRoom.getId(),
                participant.getId(),
                "차단 전 상대방 메시지",
                LocalDateTime.of(2026, 7, 9, 9, 0)
        );
        insertBlock(user.getId(), participant.getId(), LocalDateTime.of(2026, 7, 9, 10, 0));
        insertMessage(
                chatRoom.getId(),
                participant.getId(),
                "숨겨질 상대방 메시지 1",
                LocalDateTime.of(2026, 7, 9, 11, 0)
        );
        insertMessage(
                chatRoom.getId(),
                participant.getId(),
                "숨겨질 상대방 메시지 2",
                LocalDateTime.of(2026, 7, 9, 12, 0)
        );
        Long latestMyMessageId = insertMessage(
                chatRoom.getId(),
                user.getId(),
                "최신 내 메시지",
                LocalDateTime.of(2026, 7, 9, 13, 0)
        );
        insertMessage(
                chatRoom.getId(),
                participant.getId(),
                "숨겨질 상대방 메시지 3",
                LocalDateTime.of(2026, 7, 9, 14, 0)
        );

        // when
        ChatMessageListResult firstPage = chatMessageService.getMessages(
                user.getId(),
                chatRoom.getId(),
                null,
                null,
                2
        );

        // then
        assertThat(firstPage.hasNext()).isTrue();
        assertThat(firstPage.nextCursorMessageId()).isEqualTo(beforeBlockMessageId);
        assertThat(firstPage.messages())
                .extracting(message -> message.message().getId())
                .containsExactly(latestMyMessageId, beforeBlockMessageId);

        // when
        ChatMessageListResult secondPage = chatMessageService.getMessages(
                user.getId(),
                chatRoom.getId(),
                firstPage.nextCursorSentAt(),
                firstPage.nextCursorMessageId(),
                2
        );

        // then
        assertThat(secondPage.hasNext()).isFalse();
        assertThat(secondPage.messages())
                .extracting(message -> message.message().getId())
                .containsExactly(oldestMessageId);
    }

    @DisplayName("내가 상대방을 차단했으면 채팅방 목록의 마지막 메시지와 읽지 않은 수에 차단 이후 메시지가 반영되지 않는다")
    @Test
    void getChatRooms_blockedPartner_excludesPartnerMessagesAfterBlock() {
        // given
        User user = userRepository.save(createUser("user@test.com", "provider-user", "사용자"));
        User participant = userRepository.save(
                createUser("participant@test.com", "provider-participant", "상대방")
        );
        ChatRoom chatRoom = chatRoomService.createOrGetChatRoom(
                user.getId(),
                participant.getId()
        ).chatRoom();
        insertMessage(
                chatRoom.getId(),
                participant.getId(),
                "차단 전 상대방 메시지",
                LocalDateTime.of(2026, 7, 9, 10, 0)
        );
        insertBlock(user.getId(), participant.getId(), LocalDateTime.of(2026, 7, 9, 11, 0));
        insertMessage(
                chatRoom.getId(),
                participant.getId(),
                "차단 후 상대방 메시지 1",
                LocalDateTime.of(2026, 7, 9, 12, 0)
        );
        insertMessage(
                chatRoom.getId(),
                participant.getId(),
                "차단 후 상대방 메시지 2",
                LocalDateTime.of(2026, 7, 9, 13, 0)
        );

        // when
        ChatRoomListResult result = chatRoomService.getChatRooms(user.getId(), 0, 20);
        ChatRoomListItemResult notificationItem = chatRoomService.getChatRoomListItemForNotification(
                user.getId(),
                chatRoom.getId()
        );

        // then
        assertThat(result.chatRooms())
                .extracting(
                        ChatRoomListItemResult::lastMessage,
                        ChatRoomListItemResult::lastMessageSentAt,
                        ChatRoomListItemResult::unreadMessageCount
                )
                .containsExactly(tuple("차단 전 상대방 메시지", LocalDateTime.of(2026, 7, 9, 10, 0), 1L));
        assertThat(notificationItem).isEqualTo(result.chatRooms().get(0));
    }

    @DisplayName("내가 차단한 상대방이 메시지를 보내도 채팅방 목록에서 해당 채팅방의 순서가 올라가지 않는다")
    @Test
    void getChatRooms_blockedPartnerSendsMessage_doesNotMoveChatRoomUp() {
        // given
        User user = userRepository.save(createUser("user@test.com", "provider-user", "사용자"));
        User blockedParticipant = userRepository.save(
                createUser("blocked@test.com", "provider-blocked", "차단한상대")
        );
        User otherParticipant = userRepository.save(
                createUser("other@test.com", "provider-other", "다른상대")
        );
        ChatRoom blockedChatRoom = chatRoomService.createOrGetChatRoom(
                user.getId(),
                blockedParticipant.getId()
        ).chatRoom();
        ChatRoom otherChatRoom = chatRoomService.createOrGetChatRoom(
                user.getId(),
                otherParticipant.getId()
        ).chatRoom();
        insertMessage(
                blockedChatRoom.getId(),
                blockedParticipant.getId(),
                "차단 전 메시지",
                LocalDateTime.of(2026, 7, 9, 10, 0)
        );
        insertBlock(user.getId(), blockedParticipant.getId(), LocalDateTime.of(2026, 7, 9, 10, 30));
        insertMessage(
                otherChatRoom.getId(),
                otherParticipant.getId(),
                "다른 상대방 메시지",
                LocalDateTime.of(2026, 7, 9, 11, 0)
        );
        insertMessage(
                blockedChatRoom.getId(),
                blockedParticipant.getId(),
                "차단 후 메시지",
                LocalDateTime.of(2026, 7, 9, 12, 0)
        );

        // when
        ChatRoomListResult result = chatRoomService.getChatRooms(user.getId(), 0, 20);

        // then
        assertThat(result.chatRooms())
                .extracting(ChatRoomListItemResult::chatRoomId)
                .containsExactly(otherChatRoom.getId(), blockedChatRoom.getId());
    }

    @DisplayName("상대방이 나를 차단했어도 내 채팅방 목록에는 내가 보낸 마지막 메시지가 그대로 보인다")
    @Test
    void getChatRooms_blockedByPartner_showsMyLatestMessage() {
        // given
        User user = userRepository.save(createUser("user@test.com", "provider-user", "사용자"));
        User participant = userRepository.save(
                createUser("participant@test.com", "provider-participant", "상대방")
        );
        ChatRoom chatRoom = chatRoomService.createOrGetChatRoom(
                user.getId(),
                participant.getId()
        ).chatRoom();
        insertMessage(
                chatRoom.getId(),
                participant.getId(),
                "차단 전 상대방 메시지",
                LocalDateTime.of(2026, 7, 9, 10, 0)
        );
        insertBlock(participant.getId(), user.getId(), LocalDateTime.of(2026, 7, 9, 11, 0));
        insertMessage(
                chatRoom.getId(),
                user.getId(),
                "차단당한 후 내 메시지",
                LocalDateTime.of(2026, 7, 9, 12, 0)
        );

        // when
        ChatRoomListResult result = chatRoomService.getChatRooms(user.getId(), 0, 20);

        // then
        assertThat(result.chatRooms())
                .extracting(
                        ChatRoomListItemResult::lastMessage,
                        ChatRoomListItemResult::unreadMessageCount
                )
                .containsExactly(tuple("차단당한 후 내 메시지", 1L));
    }

    @DisplayName("전송자를 차단한 멤버는 메시지 수신 대상에서 제외된다")
    @Test
    void getMessageRecipientIds_blockedSender_excludesBlocker() {
        // given
        User user = userRepository.save(createUser("user@test.com", "provider-user", "사용자"));
        User participant = userRepository.save(
                createUser("participant@test.com", "provider-participant", "상대방")
        );
        ChatRoom chatRoom = chatRoomService.createOrGetChatRoom(
                user.getId(),
                participant.getId()
        ).chatRoom();
        chatUserBlockService.blockChatPartner(user.getId(), chatRoom.getId());

        // when, then
        assertThat(chatRoomService.getMessageRecipientIds(chatRoom.getId(), participant.getId()))
                .containsExactly(participant.getId());
        assertThat(chatRoomService.getMessageRecipientIds(chatRoom.getId(), user.getId()))
                .containsExactlyInAnyOrder(user.getId(), participant.getId());
    }

    @DisplayName("전송자를 신고한 멤버는 메시지 수신 대상에서 제외된다")
    @Test
    void getMessageRecipientIds_reportedSender_excludesReporter() {
        // given
        User user = userRepository.save(createUser("user@test.com", "provider-user", "사용자"));
        User participant = userRepository.save(
                createUser("participant@test.com", "provider-participant", "상대방")
        );
        ChatRoom chatRoom = chatRoomService.createOrGetChatRoom(
                user.getId(),
                participant.getId()
        ).chatRoom();
        chatUserReportRepository.save(new ChatUserReport(chatRoom, user, participant, "부적절한 언행"));

        // when, then
        assertThat(chatRoomService.getMessageRecipientIds(chatRoom.getId(), participant.getId()))
                .containsExactly(participant.getId());
    }

    private User createUser(
            String email,
            String providerId,
            String nickname
    ) {

        return User.builder()
                .email(email)
                .provider(AuthProvider.KAKAO)
                .providerId(providerId)
                .nickname(nickname)
                .build();
    }

    private Long insertMessage(
            Long chatRoomId,
            Long senderId,
            String message,
            LocalDateTime createdAt
    ) {

        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbcTemplate.update(connection -> {
                    var preparedStatement = connection.prepareStatement(
                            """
                                    INSERT INTO chat_message (chat_room_id, sender_id, message, created_at)
                                    VALUES (?, ?, ?, ?)
                                    """,
                            java.sql.Statement.RETURN_GENERATED_KEYS
                    );
                    preparedStatement.setLong(1, chatRoomId);
                    preparedStatement.setLong(2, senderId);
                    preparedStatement.setString(3, message);
                    preparedStatement.setObject(4, createdAt);
                    return preparedStatement;
                },
                keyHolder
        );

        Number key = keyHolder.getKey();
        assertThat(key)
                .as("chat_message insert generated key")
                .isNotNull();

        return key.longValue();
    }

    private void insertExchangedMessages(
            Long chatRoomId,
            Long userId,
            Long participantId,
            int count
    ) {

        LocalDateTime baseTime = LocalDateTime.of(2026, 7, 7, 14, 0);
        for (int i = 0; i < count; i++) {
            Long senderId = i % 2 == 0 ? userId : participantId;
            insertMessage(chatRoomId, senderId, "메시지" + i, baseTime.plusMinutes(i));
        }
    }

    private void updateLastReadMessageId(
            Long chatRoomId,
            Long userId,
            Long lastReadMessageId
    ) {

        jdbcTemplate.update(
                """
                        UPDATE chat_room_member
                        SET last_read_message_id = ?
                        WHERE chat_room_id = ?
                          AND user_id = ?
                        """,
                lastReadMessageId,
                chatRoomId,
                userId
        );
    }

    private void updateChatRoomCreatedAt(
            Long chatRoomId,
            LocalDateTime createdAt
    ) {

        jdbcTemplate.update(
                """
                        UPDATE chat_room
                        SET created_at = ?
                        WHERE id = ?
                        """,
                createdAt,
                chatRoomId
        );
    }

    private void insertBlock(
            Long blockerId,
            Long blockedId,
            LocalDateTime createdAt
    ) {

        jdbcTemplate.update(
                """
                        INSERT INTO chat_user_block (blocker_id, blocked_id, created_at)
                        VALUES (?, ?, ?)
                        """,
                blockerId,
                blockedId,
                createdAt
        );
    }

    private void insertReport(
            Long chatRoomId,
            Long reporterId,
            Long reportedId,
            LocalDateTime createdAt
    ) {

        jdbcTemplate.update(
                """
                        INSERT INTO chat_user_report (chat_room_id, reporter_id, reported_id, created_at)
                        VALUES (?, ?, ?, ?)
                        """,
                chatRoomId,
                reporterId,
                reportedId,
                createdAt
        );
    }

    private void cleanUp() {
        jdbcTemplate.update("UPDATE chat_room_member SET last_read_message_id = NULL");
        jdbcTemplate.update("DELETE FROM chat_message");
        chatUserReportRepository.deleteAllInBatch();
        chatUserBlockRepository.deleteAllInBatch();
        chatRoomMemberRepository.deleteAllInBatch();
        chatRoomRepository.deleteAllInBatch();
        userRepository.deleteAllInBatch();
    }
}
