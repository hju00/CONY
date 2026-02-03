package com.cony.manage.domain.user.dto;

import com.cony.manage.domain.user.entity.User;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;

@Getter
@Builder
@AllArgsConstructor
public class UserDashboardResponseDto {
    private String name;                   // 사용자 이름
    private String email;                  // 이메일
    private String profileImageUrl;        // 프로필 이미지 URL
    private Long pointBalance;             // 포인트 잔액
    private UserActivityStatsDto stats;    // 활동 통계
    private SocialAccountDto socialAccount; // 연동된 소셜 계정 정보

    public static UserDashboardResponseDto of(User user, UserActivityStatsDto stats) {
        return UserDashboardResponseDto.builder()
                .name(user.getName())
                .email(user.getEmail())
                .profileImageUrl(user.getProfileImageUrl())
                .pointBalance(user.getPointBalance())
                .stats(stats)
                .socialAccount(SocialAccountDto.from(user.getOauthProvider()))
                .build();
    }
}
