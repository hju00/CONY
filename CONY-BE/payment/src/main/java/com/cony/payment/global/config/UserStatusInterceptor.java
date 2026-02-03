package com.cony.payment.global.config;

import com.cony.payment.domain.user.entity.User;
import com.cony.payment.domain.user.enums.UserStatus;
import com.cony.payment.domain.user.repository.UserRepository;
import com.cony.payment.global.auth.CustomUserDetails;
import com.cony.payment.global.error.CustomException;
import com.cony.payment.global.error.ErrorCode;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.HandlerMapping;

import java.util.Map;

@Slf4j
@Component
@RequiredArgsConstructor
public class UserStatusInterceptor implements HandlerInterceptor {

    private final UserRepository userRepository;

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        // 1. SecurityContextHolder에서 인증된 사용자 ID 추출
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        Long authUserId = null;

        if (authentication != null && authentication.getPrincipal() instanceof CustomUserDetails) {
            authUserId = ((CustomUserDetails) authentication.getPrincipal()).getUserId();
        }

        // 2. 경로 변수나 쿼리 파라미터에서 userId 추출
        String userIdStr = extractUserId(request);
        Long requestedUserId = null;
        if (userIdStr != null) {
            try {
                requestedUserId = Long.parseLong(userIdStr);
            } catch (NumberFormatException ignored) {}
        }

        // 3. 검증할 대상 ID 결정 (인증된 사용자 우선, 없으면 요청된 ID)
        Long targetUserId = (authUserId != null) ? authUserId : requestedUserId;

        if (targetUserId != null) {
            User user = userRepository.findById(targetUserId)
                    .orElseThrow(() -> new CustomException(ErrorCode.USER_NOT_FOUND));

            if (user.getStatus() != UserStatus.ACTIVE) {
                log.warn("제한된 사용자 접근 시도: userId={}, status={}", targetUserId, user.getStatus());
                throw new CustomException(ErrorCode.USER_SUSPENDED);
            }
        }

        return true;
    }

    private String extractUserId(HttpServletRequest request) {
        // 1. 쿼리 파라미터에서 추출 (?userId=1)
        String userId = request.getParameter("userId");
        if (userId != null) return userId;

        // 2. 경로 변수에서 추출 (/users/{userId} 등)
        Map<String, String> pathVariables = (Map<String, String>) request.getAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE);
        if (pathVariables != null && pathVariables.containsKey("userId")) {
            return pathVariables.get("userId");
        }

        return null;
    }
}
