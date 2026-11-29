package org.sopt.buddys.domain.post.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.FutureOrPresent;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;
import org.sopt.buddys.domain.post.entity.AgeCondition;
import org.sopt.buddys.domain.post.entity.CompanionType;
import org.sopt.buddys.domain.post.entity.GenderCondition;
import org.sopt.buddys.domain.post.entity.RecruitmentCountType;

public record CreatePostRequest(
    @Schema(description = "국가 ID", example = "1")
    @NotNull
    Long countryId,

    @Schema(description = "도시 ID. 선택사항이며, 미전달 시 도시 미정", example = "10")
    Long cityId,

    @Schema(description = "동행 시작일", example = "2026-09-06")
    @NotNull
    @FutureOrPresent
    LocalDate startDate,

    @Schema(description = "동행 종료일", example = "2026-09-19")
    @NotNull
    @FutureOrPresent
    LocalDate endDate,

    @Schema(description = "게시글 제목. 최대 40자", example = "주말에 파리 근교 함께 가실 분!")
    @NotBlank
    @Size(max = 40)
    String title,

    @Schema(description = "게시글 본문. 최대 300자", maxLength = 300, example = "안녕하세요. 파리 근교 여행 동행을 구합니다.")
    @NotBlank
    @Size(max = 300, message = "본문은 300자 이하로 입력해 주세요.")
    String content,

    @Schema(
        description = "희망 나이 조건. EARLY_20S(20대 초반), MID_20S(20대 중반), "
            + "LATE_20S(20대 후반), OVER_30S(30대 이상). 중복 선택 가능",
        example = "[\"EARLY_20S\", \"MID_20S\"]"
    )
    @NotEmpty
    List<@NotNull AgeCondition> ageConditions,

    @Schema(description = "성별 조건. MALE(남성), FEMALE(여성). 성별 무관은 모두 선택", example = "[\"MALE\", \"FEMALE\"]")
    @NotEmpty
    List<@NotNull GenderCondition> genderConditions,

    @Schema(
        description = "동행 유형 목록. 한 개 이상 선택하며 같은 유형을 중복으로 보낼 수 없습니다. "
            + "FULL_TRIP(여행 전체 동행), PARTIAL_TRIP(여행 부분 동행), "
            + "ACCOMMODATION_SHARE(숙박 공유), TOUR(투어 동행), MEAL(식사 동행), "
            + "DAILY_LIFE(생활 동행), GROUP_PURCHASE(공동 구매)",
        example = "[\"FULL_TRIP\", \"MEAL\"]"
    )
    @NotEmpty
    List<@NotNull CompanionType> companionTypes,

    @Schema(
        description = "모집 인원. UNDECIDED(미정), ONE(1인), TWO(2인), THREE(3인), FOUR_OR_MORE(4인 이상)",
        example = "TWO"
    )
    @NotNull
    RecruitmentCountType recruitmentCountType,

    @Schema(description = "연결할 태그 ID 목록", example = "[1, 2, 3]")
    @NotEmpty
    List<@NotNull Long> tagIds,

    @Schema(description = "이미 업로드된 게시글 이미지 URL 목록", example = "[\"https://example.com/post-image.png\"]")
    @Size(max = 10)
    List<@NotBlank @Size(max = 512) String> imageUrls
) {
}
