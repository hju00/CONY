package com.cony.manage.domain.notification.service;

import com.cony.manage.domain.notification.dto.NotificationResponseDto;
import com.cony.manage.domain.notification.entity.Notification;
import com.cony.manage.domain.notification.repository.NotificationRepository;
import com.cony.manage.domain.user.entity.User;
import com.cony.manage.domain.user.repository.UserRepository;
import com.cony.manage.domain.user.service.FcmNotificationService;
import com.cony.manage.global.error.CustomException;
import com.cony.manage.global.error.ErrorCode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class NotificationService {

    private final NotificationRepository notificationRepository;
    private final FcmNotificationService fcmNotificationService;
    private final UserRepository userRepository;

    public List<NotificationResponseDto> getMyNotifications(Long userId) {
        return notificationRepository.findAllByUserIdOrderByCreatedAtDesc(userId).stream()
                .map(NotificationResponseDto::from)
                .collect(Collectors.toList());
    }

    public int getUnreadCount(Long userId) {
        return notificationRepository.countByUserIdAndIsReadFalse(userId);
    }

    @Transactional
    public void markAsRead(Long notificationId, Long userId) {
        Notification notification = notificationRepository.findById(notificationId)
                .orElseThrow(() -> new CustomException(ErrorCode.NOTIFICATION_NOT_FOUND));

        if (!notification.getUser().getId().equals(userId)) {
            throw new CustomException(ErrorCode.FORBIDDEN_USER);
        }

        notification.read();
    }

    @Transactional
    public void markAllAsRead(List<Long> notificationIds, Long userId) {
        if (notificationIds == null || notificationIds.isEmpty()) {
            return;
        }
        notificationRepository.updateIsReadTrueByIdIn(notificationIds, userId);
    }

    /**
     * 테스트용: 현재 사용자에게 유효기간 임박 알림 전송
     */
    @Transactional
    public void sendTestExpiryNotification(Long userId) {
        try {
            // 사용자 FCM 토큰 확인
            User user = userRepository.findById(userId)
                    .orElseThrow(() -> new IllegalArgumentException("사용자를 찾을 수 없습니다."));
            
            if (user.getFcmToken() == null || user.getFcmToken().isEmpty()) {
                log.warn("테스트 알림 전송 실패: userId={}의 FCM 토큰이 등록되지 않았습니다.", userId);
                throw new RuntimeException("FCM 토큰이 등록되지 않았습니다. 앱에서 로그인 후 FCM 토큰이 등록되었는지 확인해주세요.");
            }
            
            log.info("테스트 알림 전송 시작: userId={}, fcmToken={}", userId, 
                    user.getFcmToken().substring(0, Math.min(20, user.getFcmToken().length())) + "...");
            
            String title = "기프티콘 만료 예정 알림";
            String body = "테스트: 유효기간이 7일 남은 기프티콘이 있습니다.";
            fcmNotificationService.sendGifticonExpiryNotification(userId, body);
            log.info("테스트 만료 알림 전송 완료: userId={}", userId);
        } catch (Exception e) {
            log.error("테스트 만료 알림 전송 실패: userId={}, error={}", userId, e.getMessage(), e);
            throw new RuntimeException("알림 전송에 실패했습니다: " + e.getMessage(), e);
        }
    }
}
