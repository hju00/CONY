package com.cony.payment.infrastructure.ai.client;

import com.cony.payment.global.error.CustomException;
import com.cony.payment.global.error.ErrorCode;
import com.cony.payment.infrastructure.ai.config.AiServerProperties;
import com.cony.payment.infrastructure.ai.dto.AiRecommendationRequest;
import com.cony.payment.infrastructure.ai.dto.AiRecommendationResponse;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestTemplate;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * AI 서버 API 호출 클라이언트
 * - 기프티콘 이미지 분석
 * - 사기 탐지 등
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AiClient {

    private final RestTemplate restTemplate;
    private final AiServerProperties aiServerProperties;

    /**
     * AI 분석 요청 (예시)
     * 실제 AI 서버 API 스펙에 맞춰 수정 필요
     *
     * @param request 분석 요청 데이터
     * @return 분석 결과
     */

    public Map<String, Object> analyze(Map<String, Object> request) {
        String url = aiServerProperties.getAnalyzeUrl();
        log.info("AI 서버 분석 요청: url={}, data={}", url, request); // 요청 데이터 로깅 추가

        try {
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);

            HttpEntity<Map<String, Object>> entity = new HttpEntity<>(request, headers);

            @SuppressWarnings("unchecked")
            Map<String, Object> response = restTemplate.postForObject(url, entity, Map.class);

            log.info("AI 서버 분석 완료");
            return response;

        } catch (HttpClientErrorException e) {
            log.error("AI 서버 호출 실패: status={}, body={}", e.getStatusCode(), e.getResponseBodyAsString());
            throw new CustomException(ErrorCode.AI_SERVER_ERROR);

        } catch (Exception e) {
            log.error("AI 서버 통신 오류: type={}, message={}, cause={}",
                    e.getClass().getName(),
                    e.getMessage(),
                    e.getCause() != null ? e.getCause().toString() : "null",
                    e);
            throw new CustomException(ErrorCode.AI_SERVER_ERROR);
        }
    }

    /**
     * 개인화 추천 요청
     *
     * @param request 사용자 로그 데이터
     * @param limit   추천 개수
     * @return 추천된 Sale ID 목록
     */
    public List<Long> getRecommendations(
            AiRecommendationRequest request, int limit) {
        String url = aiServerProperties.getUrl() + "/recommend/personal?limit=" + limit;
        log.info("AI 서버 개인화 추천 요청: url={}, logCount={}", url, request.getUserLog().size());

        try {
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);

            HttpEntity<AiRecommendationRequest> entity = new HttpEntity<>(request, headers);

            // AI 서버 응답이 AiRecommendationResponse 구조임
            ResponseEntity<AiRecommendationResponse> response = restTemplate
                    .exchange(
                            url,
                            HttpMethod.POST,
                            entity,
                            AiRecommendationResponse.class);

            if (response.getBody() != null && response.getBody().getData() != null) {
                List<Long> items = response.getBody().getData().getItems();
                log.info("AI 추천 결과 수신: count={}", items != null ? items.size() : 0);
                return items != null ? items : Collections.emptyList();
            }

            return Collections.emptyList();

        } catch (Exception e) {
            log.error("AI 서버 추천 요청 실패: type={}, message={}, cause={}",
                    e.getClass().getName(),
                    e.getMessage(),
                    e.getCause() != null ? e.getCause().toString() : "null",
                    e);
            // 추천 실패 시 빈 리스트 반환하여 Fallback(일반 추천 등) 가능하도록 함
            return Collections.emptyList();
        }
    }


    /**
     * 임베딩 생성 및 수정 요청
     *
     * @param saleId        판매 글 ID
     * @param contentText   임베딩 텍스트
     * @param saleStatus    판매 상태
     * @return 
     */
    public void upsertEmbedding(Long saleId, String contentText, String saleStatus) {
        String url = aiServerProperties.getEmbeddingUpsertUrl(saleId);
        log.info("AI 임베딩 생성 및 수정 요청: url={}, saleId={}", url, saleId);

        try {
            // 요청 헤더: JSON 바디 전송
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);

            // 요청 바디: 판매글 텍스트와 상태를 전달
            Map<String, Object> body = new HashMap<>();
            body.put("content_text", contentText);
            body.put("sale_status", saleStatus);

            // PUT /embedding/{saleId} 호출 (임베딩 생성/업데이트)
            HttpEntity<Map<String, Object>> entity = new HttpEntity<>(body, headers);
            restTemplate.exchange(url, HttpMethod.PUT, entity, Void.class);

            log.info("AI 임베딩 생성 및 수정 성공: saleId={}", saleId);

        } catch (HttpClientErrorException e) {
            log.error("AI 임베딩 생성 및 수정 실패: status={}, body={}", e.getStatusCode(), e.getResponseBodyAsString());
            throw new CustomException(ErrorCode.AI_EMBEDDING_UPSERT_FAILED);

        } catch (Exception e) {
            log.error("AI 임베딩 생성 및 수정 에러: type={}, message={}, cause={}",
                    e.getClass().getName(),
                    e.getMessage(),
                    e.getCause() != null ? e.getCause().toString() : "null",
                    e);
            throw new CustomException(ErrorCode.AI_EMBEDDING_UPSERT_FAILED);
        }
    }

    /**
     * 임베딩 판매 상태 수정 요청
     *
     * @param saleId        판매 글 ID
     * @param saleStatus    판매 상태
     * @return 
     */
    public void updateEmbeddingStatus(Long saleId, String saleStatus) {
        String url = aiServerProperties.getEmbeddingStatusUpdateUrl(saleId);
        log.info("AI 임베딩 판매 상태 수정 요청: url={}, saleId={}", url, saleId);

        try {
            // 요청 헤더: JSON 바디 전송
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);

            // 요청 바디: 판매글 상태만 전달
            Map<String, Object> body = new HashMap<>();
            body.put("sale_status", saleStatus);

            // PUT /embedding/{saleId}/status 호출 (메타데이터의 상태만 변경)
            HttpEntity<Map<String, Object>> entity = new HttpEntity<>(body, headers);
            ResponseEntity<Void> response = restTemplate.exchange(url, HttpMethod.PUT, entity, Void.class);

            log.info("AI 임베딩 판매 상태 수정 성공: saleId={}, status={}", saleId, response.getStatusCode());

        } catch (HttpClientErrorException e) {
            log.error("AI 임베딩 판매 상태 수정 실패: status={}, body={}", e.getStatusCode(), e.getResponseBodyAsString());
            throw new CustomException(ErrorCode.AI_EMBEDDING_STATUS_UPDATE_FAILED);

        } catch (Exception e) {
            log.error("AI 임베딩 판매 상태 수정 에러: type={}, message={}, cause={}",
                    e.getClass().getName(),
                    e.getMessage(),
                    e.getCause() != null ? e.getCause().toString() : "null",
                    e);
            throw new CustomException(ErrorCode.AI_EMBEDDING_STATUS_UPDATE_FAILED);
        }
    }
}
