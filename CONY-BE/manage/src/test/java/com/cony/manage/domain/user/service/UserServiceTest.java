package com.cony.manage.domain.user.service;

import com.cony.manage.domain.gifticon.repository.GifticonRepository;
import com.cony.manage.domain.room.enums.RoomRole;
import com.cony.manage.domain.room.repository.RoomMemberRepository;
import com.cony.manage.domain.user.dto.UserDashboardResponseDto;
import com.cony.manage.domain.user.dto.WithdrawalCheckResponseDto;
import com.cony.manage.domain.user.entity.User;
import com.cony.manage.domain.user.enums.OAuthProvider;
import com.cony.manage.domain.user.enums.Role;
import com.cony.manage.domain.user.enums.UserStatus;
import com.cony.manage.domain.user.repository.UserRepository;
import com.cony.manage.global.error.CustomException;
import com.cony.manage.global.error.ErrorCode;
import com.cony.manage.infrastructure.payment.client.PaymentClient;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class UserServiceTest {

    @InjectMocks
    private UserService userService;

    @Mock
    private UserRepository userRepository;

    @Mock
    private GifticonRepository gifticonRepository;

    @Mock
    private RoomMemberRepository roomMemberRepository;

    @Mock
    private PaymentClient paymentClient;

    private User createUser(Long id) {
        User user = User.builder()
                .name("홍길동")
                .email("test@example.com")
                .profileImageUrl("https://example.com/profile.jpg")
                .role(Role.USER)
                .oauthProvider(OAuthProvider.KAKAO)
                .oauthId("kakao_123")
                .build();
        ReflectionTestUtils.setField(user, "id", id);
        ReflectionTestUtils.setField(user, "pointBalance", 10000L);
        ReflectionTestUtils.setField(user, "status", UserStatus.ACTIVE);
        return user;
    }

    private User createWithdrawnUser(Long id) {
        User user = createUser(id);
        ReflectionTestUtils.setField(user, "status", UserStatus.WITHDRAWN);
        return user;
    }

    // ==================== 대시보드 조회 ====================

    @Test
    @DisplayName("대시보드 조회 성공")
    void getDashboard_Success() {
        // given
        Long userId = 1L;
        User user = createUser(userId);

        given(userRepository.findById(userId)).willReturn(Optional.of(user));
        given(gifticonRepository.countByUserId(userId)).willReturn(5L);
        given(roomMemberRepository.countByUserId(userId)).willReturn(2L);
        given(paymentClient.getOnSaleCount(userId)).willReturn(1L);

        // when
        UserDashboardResponseDto result = userService.getDashboard(userId);

        // then
        assertThat(result.getName()).isEqualTo("홍길동");
        assertThat(result.getEmail()).isEqualTo("test@example.com");
        assertThat(result.getPointBalance()).isEqualTo(10000L);
        assertThat(result.getStats().getGifticonCount()).isEqualTo(5L);
        assertThat(result.getStats().getSharingRoomCount()).isEqualTo(2L);
        assertThat(result.getStats().getOnSaleCount()).isEqualTo(1L);
        assertThat(result.getSocialAccount().getProvider()).isEqualTo("KAKAO");
        assertThat(result.getSocialAccount().isConnected()).isTrue();
    }

    @Test
    @DisplayName("대시보드 조회 실패 - 회원 없음")
    void getDashboard_Fail_UserNotFound() {
        // given
        Long userId = 1L;
        given(userRepository.findById(userId)).willReturn(Optional.empty());

        // when & then
        assertThatThrownBy(() -> userService.getDashboard(userId))
                .isInstanceOf(CustomException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.USER_NOT_FOUND);
    }

    @Test
    @DisplayName("대시보드 조회 실패 - 탈퇴 회원")
    void getDashboard_Fail_WithdrawnUser() {
        // given
        Long userId = 1L;
        User user = createWithdrawnUser(userId);

        given(userRepository.findById(userId)).willReturn(Optional.of(user));

        // when & then
        assertThatThrownBy(() -> userService.getDashboard(userId))
                .isInstanceOf(CustomException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.USER_ALREADY_WITHDRAWN);
    }

    // ==================== 이름 수정 ====================

    @Test
    @DisplayName("이름 수정 성공")
    void updateName_Success() {
        // given
        Long userId = 1L;
        User user = createUser(userId);
        String newName = "김철수";

        given(userRepository.findById(userId)).willReturn(Optional.of(user));

        // when
        userService.updateName(userId, newName);

        // then
        assertThat(user.getName()).isEqualTo("김철수");
    }

    @Test
    @DisplayName("이름 수정 실패 - 회원 없음")
    void updateName_Fail_UserNotFound() {
        // given
        Long userId = 1L;
        given(userRepository.findById(userId)).willReturn(Optional.empty());

        // when & then
        assertThatThrownBy(() -> userService.updateName(userId, "새이름"))
                .isInstanceOf(CustomException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.USER_NOT_FOUND);
    }

    @Test
    @DisplayName("이름 수정 실패 - 탈퇴 회원")
    void updateName_Fail_WithdrawnUser() {
        // given
        Long userId = 1L;
        User user = createWithdrawnUser(userId);

        given(userRepository.findById(userId)).willReturn(Optional.of(user));

        // when & then
        assertThatThrownBy(() -> userService.updateName(userId, "새이름"))
                .isInstanceOf(CustomException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.USER_ALREADY_WITHDRAWN);
    }

    // ==================== 탈퇴 가능 여부 확인 ====================

    @Test
    @DisplayName("탈퇴 가능 여부 확인 - 탈퇴 가능")
    void checkWithdrawal_CanWithdraw() {
        // given
        Long userId = 1L;
        User user = createUser(userId);

        given(userRepository.findById(userId)).willReturn(Optional.of(user));
        given(paymentClient.getOnSaleCount(userId)).willReturn(0L);
        given(roomMemberRepository.existsByUserIdAndRole(userId, RoomRole.OWNER)).willReturn(false);

        // when
        WithdrawalCheckResponseDto result = userService.checkWithdrawal(userId);

        // then
        assertThat(result.isCanWithdraw()).isTrue();
        assertThat(result.getRemainingPoints()).isEqualTo(10000L);
        assertThat(result.getBlockingReasons()).isEmpty();
    }

    @Test
    @DisplayName("탈퇴 가능 여부 확인 - 탈퇴 불가 (판매 중 상품)")
    void checkWithdrawal_CannotWithdraw_OnSale() {
        // given
        Long userId = 1L;
        User user = createUser(userId);

        given(userRepository.findById(userId)).willReturn(Optional.of(user));
        given(paymentClient.getOnSaleCount(userId)).willReturn(3L);
        given(roomMemberRepository.existsByUserIdAndRole(userId, RoomRole.OWNER)).willReturn(false);

        // when
        WithdrawalCheckResponseDto result = userService.checkWithdrawal(userId);

        // then
        assertThat(result.isCanWithdraw()).isFalse();
        assertThat(result.getBlockingReasons()).hasSize(1);
        assertThat(result.getBlockingReasons().get(0)).contains("판매 중인 상품이 3개");
    }

    @Test
    @DisplayName("탈퇴 가능 여부 확인 - 탈퇴 불가 (방장)")
    void checkWithdrawal_CannotWithdraw_RoomOwner() {
        // given
        Long userId = 1L;
        User user = createUser(userId);

        given(userRepository.findById(userId)).willReturn(Optional.of(user));
        given(paymentClient.getOnSaleCount(userId)).willReturn(0L);
        given(roomMemberRepository.existsByUserIdAndRole(userId, RoomRole.OWNER)).willReturn(true);

        // when
        WithdrawalCheckResponseDto result = userService.checkWithdrawal(userId);

        // then
        assertThat(result.isCanWithdraw()).isFalse();
        assertThat(result.getBlockingReasons()).hasSize(1);
        assertThat(result.getBlockingReasons().get(0)).contains("방장으로 있는 공유방");
    }

    @Test
    @DisplayName("탈퇴 가능 여부 확인 - 탈퇴 불가 (복합 조건)")
    void checkWithdrawal_CannotWithdraw_Multiple() {
        // given
        Long userId = 1L;
        User user = createUser(userId);

        given(userRepository.findById(userId)).willReturn(Optional.of(user));
        given(paymentClient.getOnSaleCount(userId)).willReturn(2L);
        given(roomMemberRepository.existsByUserIdAndRole(userId, RoomRole.OWNER)).willReturn(true);

        // when
        WithdrawalCheckResponseDto result = userService.checkWithdrawal(userId);

        // then
        assertThat(result.isCanWithdraw()).isFalse();
        assertThat(result.getBlockingReasons()).hasSize(2);
    }

    // ==================== 회원 탈퇴 ====================

    @Test
    @DisplayName("회원 탈퇴 성공")
    void withdraw_Success() {
        // given
        Long userId = 1L;
        User user = createUser(userId);

        given(userRepository.findById(userId)).willReturn(Optional.of(user));
        given(paymentClient.getOnSaleCount(userId)).willReturn(0L);
        given(roomMemberRepository.existsByUserIdAndRole(userId, RoomRole.OWNER)).willReturn(false);

        // when
        userService.withdraw(userId);

        // then
        assertThat(user.getStatus()).isEqualTo(UserStatus.WITHDRAWN);
        assertThat(user.getName()).isEqualTo("탈퇴한 회원");
        assertThat(user.getEmail()).isEqualTo("withdrawn_1@deleted.com");
        assertThat(user.getProfileImageUrl()).isNull();
        assertThat(user.getOauthId()).isNull();
        assertThat(user.isWithdrawn()).isTrue();
    }

    @Test
    @DisplayName("회원 탈퇴 실패 - 회원 없음")
    void withdraw_Fail_UserNotFound() {
        // given
        Long userId = 1L;
        given(userRepository.findById(userId)).willReturn(Optional.empty());

        // when & then
        assertThatThrownBy(() -> userService.withdraw(userId))
                .isInstanceOf(CustomException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.USER_NOT_FOUND);
    }

    @Test
    @DisplayName("회원 탈퇴 실패 - 이미 탈퇴한 회원")
    void withdraw_Fail_AlreadyWithdrawn() {
        // given
        Long userId = 1L;
        User user = createWithdrawnUser(userId);

        given(userRepository.findById(userId)).willReturn(Optional.of(user));

        // when & then
        assertThatThrownBy(() -> userService.withdraw(userId))
                .isInstanceOf(CustomException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.USER_ALREADY_WITHDRAWN);
    }

    @Test
    @DisplayName("회원 탈퇴 실패 - 탈퇴 불가 조건")
    void withdraw_Fail_CannotWithdraw() {
        // given
        Long userId = 1L;
        User user = createUser(userId);

        given(userRepository.findById(userId)).willReturn(Optional.of(user));
        given(paymentClient.getOnSaleCount(userId)).willReturn(1L);
        given(roomMemberRepository.existsByUserIdAndRole(userId, RoomRole.OWNER)).willReturn(false);

        // when & then
        assertThatThrownBy(() -> userService.withdraw(userId))
                .isInstanceOf(CustomException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.CANNOT_WITHDRAW);
    }
}
