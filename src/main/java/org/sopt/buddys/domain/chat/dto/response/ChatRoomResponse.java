package org.sopt.buddys.domain.chat.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.OffsetDateTime;
import org.sopt.buddys.domain.chat.service.result.ChatRoomResult;
import org.sopt.buddys.global.common.TimeConverter;

public record ChatRoomResponse(
    @Schema(description = "채팅방 ID", example = "1")
    Long chatRoomId,

    @Schema(description = "채팅방 생성 시각. UTC 기준입니다.", example = "2026-07-07T14:30:00Z")
    OffsetDateTime createdAt,

    @Schema(description = "상대방 사용자 정보")
    ChatParticipantResponse participant,

    @Schema(description = "상대방에게 메시지를 보낼 수 있는지 여부. "
        + "내가 상대방을 차단했거나 신고한 경우 false입니다.", example = "true")
    boolean canSendMessage,

    @Schema(description = "내가 상대방을 차단했는지 여부. 상대방이 나를 차단한 경우는 반영되지 않습니다.", example = "false")
    boolean hasBlocked,

    @Schema(description = "내가 상대방을 신고했는지 여부. 상대방이 나를 신고한 경우는 반영되지 않습니다.", example = "false")
    boolean hasReported,

    @Schema(description = "코스 기록 가능 여부. "
        + "채팅방에서 양측이 주고받은 메시지가 20개 이상이면 true입니다.", example = "false")
    boolean canRecordCourse,

    @JsonProperty("isNewRoom")
    @Schema(description = "이번 요청으로 채팅방이 새로 생성되었는지 여부. "
        + "기존 채팅방을 반환하거나 상세 조회한 경우 false입니다.",
        example = "false", requiredMode = Schema.RequiredMode.REQUIRED)
    boolean newRoom
) {

  public static ChatRoomResponse from(ChatRoomResult result) {
    return new ChatRoomResponse(
        result.chatRoom().getId(),
        TimeConverter.toCommonTime(result.chatRoom().getCreatedAt()),
        ChatParticipantResponse.from(result.participant()),
        result.canSendMessage(),
        result.hasBlocked(),
        result.hasReported(),
        result.canRecordCourse(),
        result.newRoom()
    );
  }
}
