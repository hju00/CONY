package com.cony.manage.domain.user.service;

import com.cony.manage.domain.notification.repository.NotificationRepository;
import com.cony.manage.domain.user.entity.User;
import com.cony.manage.domain.user.repository.UserRepository;
import com.google.firebase.messaging.FirebaseMessaging;
import com.google.firebase.messaging.FirebaseMessagingException;
import com.google.firebase.messaging.Message;
import com.google.firebase.messaging.Notification;

import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Slf4j
@Async
@Service
@RequiredArgsConstructor
public class FcmNotificationService {

    private final FirebaseMessaging firebaseMessaging;
    private final UserRepository userRepository;
    private final NotificationRepository notificationRepository;

    /**
     * 특정 사용자에게 알림 전송
     */
    @Transactional
    public void sendNotificationToUser(Long userId, String title, String body) {
        sendNotificationToUser(userId, title, body, null);
    }

    @Transactional
    public void sendNotificationToUser(Long userId, String title, String body, String type) {
        log.info("알림 전송 시작: userId={}, title={}, type={}", userId, title, type);
        
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new IllegalArgumentException("사용자를 찾을 수 없습니다."));

        // 알림 히스토리 저장
        com.cony.manage.domain.notification.entity.Notification notification = com.cony.manage.domain.notification.entity.Notification
                .builder()
                .user(user)
                .title(title)
                .body(body)
                .notificationType(type)
                .build();
        
        try {
            notificationRepository.save(notification);
            log.info("알림 DB 저장 완료: userId={}, notificationId={}, title={}", 
                    userId, notification.getId(), title);
        } catch (Exception e) {
            log.error("알림 DB 저장 실패: userId={}, error={}", userId, e.getMessage(), e);
            throw e; // DB 저장 실패는 예외를 다시 던짐
        }

        if (user.getFcmToken() == null || user.getFcmToken().isEmpty()) {
            log.warn("사용자 {}의 FCM 토큰이 없습니다. DB에는 저장되었지만 푸시는 전송되지 않습니다.", userId);
            return;
        }

        try {
            log.info("FCM 푸시 전송 시도: userId={}, fcmToken={}", userId, 
                    user.getFcmToken().substring(0, Math.min(20, user.getFcmToken().length())) + "...");
            sendNotification(user.getFcmToken(), title, body);
            log.info("FCM 푸시 전송 성공: userId={}", userId);
        } catch (Exception e) {
            log.error("FCM 전송 실패 (DB에는 저장됨): userId={}, error={}", userId, e.getMessage(), e);
            // 푸시 전송 실패해도 히스토리에는 남도록 예외를 삼킴
        }
    }

    /**
     * 여러 사용자에게 알림 전송
     */
    @Transactional
    public void sendNotificationToUsers(List<Long> userIds, String title, String body) {
        List<User> users = userRepository.findAllById(userIds);

        for (User user : users) {
            // 알림 히스토리 저장
            com.cony.manage.domain.notification.entity.Notification notification = com.cony.manage.domain.notification.entity.Notification
                    .builder()
                    .user(user)
                    .title(title)
                    .body(body)
                    .build();
            notificationRepository.save(notification);

            if (user.getFcmToken() != null && !user.getFcmToken().isEmpty()) {
                try {
                    sendNotification(user.getFcmToken(), title, body);
                } catch (Exception e) {
                    log.error("FCM 전송 실패 (DB에는 저장됨) - User {}: {}", user.getId(), e.getMessage());
                }
            }
        }
    }

    /**
     * FCM 토큰으로 직접 알림 전송
     */
    public void sendNotification(String fcmToken, String title, String body) {
        try {
            // Android 알림 채널 설정
            Map<String, String> data = new HashMap<>();
            data.put("title", title);
            data.put("body", body);
            data.put("click_action", "FLUTTER_NOTIFICATION_CLICK");
            
            Message message = Message.builder()
                    .setToken(fcmToken)
                    .setNotification(Notification.builder()
                            .setTitle(title)
                            .setBody(body)
                            .build())
                    .putAllData(data)
                    .setAndroid(com.google.firebase.messaging.AndroidConfig.builder()
                            .setPriority(com.google.firebase.messaging.AndroidConfig.Priority.HIGH)
                            .setNotification(com.google.firebase.messaging.AndroidNotification.builder()
                                    .setChannelId("default")
                                    .setSound("default")
                                    .setPriority(com.google.firebase.messaging.AndroidNotification.Priority.HIGH)
                                    .build())
                            .build())
                    .setApns(com.google.firebase.messaging.ApnsConfig.builder()
                            .setAps(com.google.firebase.messaging.Aps.builder()
                                    .setSound("default")
                                    .setContentAvailable(true)
                                    .build())
                            .build())
                    .build();

            String response = firebaseMessaging.send(message);
            log.info("FCM 알림 전송 성공: messageId={}, title={}, body={}", response, title, body);
        } catch (FirebaseMessagingException e) {
            log.error("FCM 알림 전송 실패: errorCode={}, errorMessage={}, fcmToken={}", 
                    e.getErrorCode(), e.getMessage(), 
                    fcmToken != null ? fcmToken.substring(0, Math.min(20, fcmToken.length())) + "..." : "null", e);
            
            // 특정 에러 코드에 대한 상세 로깅
            if (e.getErrorCode() != null) {
                log.error("FCM 에러 코드 상세: {}", e.getErrorCode());
            }
            
            throw new RuntimeException("알림 전송에 실패했습니다: " + e.getMessage(), e);
        }
    }

    /**
     * 지오펜스 알림 전송 (매장 근처 접근 시)
     */
    public void sendGeofenceNotification(Long userId, String storeName, int count) {
        String title = "근처 매장 쿠폰 알림";
        String body = String.format("%s 근처에 사용 가능한 쿠폰이 %d개 있습니다!", storeName, count);
        sendNotificationToUser(userId, title, body, "GEOFENCE");
    }

    /**
     * 기프티콘 만료 알림 전송
     */
    public void sendGifticonExpiryNotification(Long userId, String summary) {
        String title = "기프티콘 만료 예정 알림";
        sendNotificationToUser(userId, title, summary, "EXPIRY");
    }
}
