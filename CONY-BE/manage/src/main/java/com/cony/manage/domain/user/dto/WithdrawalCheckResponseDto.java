package com.cony.manage.domain.user.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;

import java.util.List;

@Getter
@Builder
@AllArgsConstructor
public class WithdrawalCheckResponseDto {
    private boolean canWithdraw;          // 탈퇴 가능 여부
    private Long remainingPoints;         // 남은 포인트
    private List<String> blockingReasons; // 탈퇴 불가 사유 목록

}
