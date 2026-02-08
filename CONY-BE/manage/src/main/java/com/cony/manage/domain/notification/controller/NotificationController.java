package com.cony.manage.domain.notification.controller;

import com.cony.manage.domain.gifticon.service.GifticonService;
import com.cony.manage.domain.notification.dto.NotificationResponseDto;
import com.cony.manage.domain.notification.service.NotificationService;
import com.cony.manage.global.auth.annotation.AuthUser;
import com.cony.manage.global.common.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/v1/notifications")
@RequiredArgsConstructor
public class NotificationController {

    private final NotificationService notificationService;
    private final GifticonService gifticonService;

    @GetMapping
    public ApiResponse<List<NotificationResponseDto>> getMyNotifications(@AuthUser Long userId) {
        return ApiResponse.success(notificationService.getMyNotifications(userId));
    }

    @PatchMapping("/{id}/read")
    public ApiResponse<Void> readNotification(@PathVariable Long id, @AuthUser Long userId) {
        notificationService.markAsRead(id, userId);
        return ApiResponse.success("알림 확인 처리되었습니다.");
    }

    @PatchMapping("/read-all")
    public ApiResponse<Void> readAllNotifications(@RequestBody List<Long> notificationIds, @AuthUser Long userId) {
        notificationService.markAllAsRead(notificationIds, userId);
        return ApiResponse.success("선택한 알림이 모두 읽음 처리되었습니다.");
    }

    /**
     * 유효기간 임박 알림 수동 트리거 (테스트용)
     * 모든 사용자의 기프티콘 중 유효기간이 7일 또는 30일 남은 기프티콘에 대해 알림을 전송합니다.
     * 
     * @param testMode 테스트 모드 (true: 만료 임박 기프티콘이 없어도 현재 사용자에게 테스트 알림 전송)
     */
    @PostMapping("/expiry/trigger")
    public ApiResponse<String> triggerExpiryNotifications(
            @AuthUser Long userId,
            @RequestParam(required = false, defaultValue = "false") boolean testMode) {
        try {
            // 모든 사용자에게 만료 임박 알림 전송
            gifticonService.sendExpirationNotifications();
            
            // 테스트 모드인 경우, 만료 임박 기프티콘이 없어도 현재 사용자에게 테스트 알림 전송
            if (testMode) {
                notificationService.sendTestExpiryNotification(userId);
            }
            
            return ApiResponse.success("유효기간 임박 알림이 전송되었습니다.");
        } catch (Exception e) {
            return ApiResponse.error("알림 전송 중 오류가 발생했습니다: " + e.getMessage());
        }
    }
}
