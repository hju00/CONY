package com.cony.payment.domain.user.controller;

import com.cony.payment.domain.sale.enums.SaleStatus;
import com.cony.payment.domain.sale.repository.SaleRepository;
import com.cony.payment.domain.user.dto.OnSaleCountResponseDto;
import com.cony.payment.global.common.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

/**
 * 내부 API - Manage 서버에서 호출
 */
@RestController
@RequestMapping("/v1/users")
@RequiredArgsConstructor
public class UserController {

    private final SaleRepository saleRepository;

    /**
     * 판매 중인 상품 개수 조회 (내부 API)
     */
    @GetMapping("/{userId}/sales/on-sale/count")
    public ApiResponse<OnSaleCountResponseDto> getOnSaleCount(@PathVariable Long userId) {
        long count = saleRepository.countBySellerIdAndStatus(userId, SaleStatus.ON_SALE);
        return ApiResponse.success("판매중 개수를 조회했습니다.", new OnSaleCountResponseDto(count));
    }
}
