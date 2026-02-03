package com.cony.manage.domain.user.dto;

import com.cony.manage.domain.user.enums.OAuthProvider;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;

@Getter
@Builder
@AllArgsConstructor
public class SocialAccountDto {
    private String provider;       // OAuth 제공자 코드 (KAKAO, GOOGLE)
    private String providerName;   // OAuth 제공자 이름 (Kakao, Google)
    private boolean connected;     // 소셜 계정 연동 여부

    public static SocialAccountDto from(OAuthProvider oauthProvider) {
        if (oauthProvider == null) {
            return SocialAccountDto.builder()
                    .provider(null)
                    .providerName(null)
                    .connected(false)
                    .build();
        }

        String providerName = switch (oauthProvider) {
            case KAKAO -> "Kakao";
            case GOOGLE -> "Google";
        };

        return SocialAccountDto.builder()
                .provider(oauthProvider.name())
                .providerName(providerName)
                .connected(true)
                .build();
    }
}
