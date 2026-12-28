package org.sopt.buddys.domain.user.dto.response;

import com.fasterxml.jackson.annotation.JsonFormat;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.YearMonth;
import java.util.List;
import org.sopt.buddys.domain.user.entity.User;
import org.sopt.buddys.domain.user.service.result.UserProfileResult;

public record UserProfileResponse(
    @Schema(description = "사용자 ID", example = "1", requiredMode = Schema.RequiredMode.REQUIRED)
    Long userId,

    @Schema(description = "닉네임", example = "버디", requiredMode = Schema.RequiredMode.REQUIRED)
    String nickname,

    @Schema(
        description = "프로필 이미지 URL",
        example = "https://example.com/profile.png",
        requiredMode = Schema.RequiredMode.REQUIRED
    )
    String profileImageUrl,

    @Schema(description = "자기소개", example = "같이 여행해요!", requiredMode = Schema.RequiredMode.REQUIRED)
    String bio,

    @Schema(
        description = "학교 이메일 인증 여부",
        example = "true",
        requiredMode = Schema.RequiredMode.REQUIRED
    )
    boolean universityEmailVerified,

    @Schema(
        description = "파견교 서류 인증 여부",
        example = "true",
        requiredMode = Schema.RequiredMode.REQUIRED
    )
    boolean exchangeDocumentVerified,

    @Schema(
        description = "사용자가 지정한 순서대로 정렬된 전체 취향 태그",
        requiredMode = Schema.RequiredMode.REQUIRED
    )
    List<OrderedTagResponse> orderedTags,

    @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM")
    @Schema(description = "파견 시작 월(YYYY-MM). 입력하지 않은 경우 null입니다.",
        type = "string", example = "2027-03", nullable = true)
    YearMonth exchangeStartDate,

    @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM")
    @Schema(description = "파견 종료 월(YYYY-MM). 입력하지 않은 경우 null입니다.",
        type = "string", example = "2027-08", nullable = true)
    YearMonth exchangeEndDate
) {

  public static UserProfileResponse from(UserProfileResult result) {
    User user = result.user();
    return new UserProfileResponse(
        user.getId(),
        user.getDisplayNickname(),
        user.getProfileImageUrl(),
        user.getIntroduction(),
        user.isUniversityVerified(),
        user.isExchangeVerified(),
        result.orderedTags().stream().map(OrderedTagResponse::from).toList(),
        user.getExchangeStartDate(),
        user.getExchangeEndDate()
    );
  }
}
