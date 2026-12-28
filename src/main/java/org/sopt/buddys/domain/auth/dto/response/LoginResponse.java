package org.sopt.buddys.domain.auth.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;

public record LoginResponse(
    @Schema(description = "사용자 ID", example = "1", requiredMode = Schema.RequiredMode.REQUIRED) Long userId,
    @Schema(description = "API 인증에 사용하는 Access Token", requiredMode = Schema.RequiredMode.REQUIRED) String accessToken,
    @Schema(description = "온보딩(성별/생년월일/태그 3개) 완료 여부") boolean onboardingCompleted,
    @JsonProperty("isNewUser")
    @Schema(description = "이번 로그인으로 새로 가입했는지 여부. 기존 회원의 로그인과 JWT 재발급은 항상 false입니다.",
        example = "false", requiredMode = Schema.RequiredMode.REQUIRED) boolean newUser
) {

  public static LoginResponse from(AuthTokens tokens) {
    return new LoginResponse(
        tokens.userId(),
        tokens.accessToken(),
        tokens.onboardingCompleted(),
        tokens.newUser()
    );
  }
}
