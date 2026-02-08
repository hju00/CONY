package com.cony.manage.domain.gifticon.service;

import com.cony.manage.domain.gifticon.dto.*;
import com.cony.manage.domain.gifticon.entity.*;
import com.cony.manage.domain.gifticon.enums.GifticonStatus;
import com.cony.manage.domain.gifticon.enums.GifticonType;
import com.cony.manage.domain.gifticon.enums.ImageType;
import com.cony.manage.domain.gifticon.repository.*;
import com.cony.manage.domain.user.entity.User;
import com.cony.manage.domain.user.repository.UserRepository;
import com.cony.manage.domain.user.service.FcmNotificationService;
import com.cony.manage.domain.room.entity.Room;
import com.cony.manage.domain.room.entity.RoomMember;
import com.cony.manage.domain.room.enums.RoomRole;
import com.cony.manage.domain.room.repository.RoomRepository;
import com.cony.manage.domain.room.repository.RoomMemberRepository;
import com.cony.manage.global.error.CustomException;
import com.cony.manage.global.error.ErrorCode;
import com.cony.manage.infrastructure.image.FileUploader;
import com.cony.manage.infrastructure.payment.client.PaymentClient;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestClient;
import org.springframework.web.multipart.MultipartFile;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class GifticonServiceImpl implements GifticonService {
    private final GifticonRepository gifticonRepository;
    private final GifticonImageRepository gifticonImageRepository;
    private final BrandRepository brandRepository;
    private final CategoryRepository categoryRepository;
    private final UserRepository userRepository;
    private final GifticonUsageLogRepository gifticonUsageLogRepository;
    private final StoreGeoService storeGeoService;
    private final RoomRepository roomRepository;
    private final RoomMemberRepository roomMemberRepository;

    private final FileUploader fileUploader;
    private final RestClient restClient;
    private final ObjectMapper objectMapper;
    private final FcmNotificationService fcmNotificationService;
    private final PaymentClient paymentClient;

    @Override
    public List<GifticonAnalysisResponseDto> analyzeGifticon(List<MultipartFile> images) {
        List<GifticonAnalysisResponseDto> results = new ArrayList<>();

        for (MultipartFile image : images) {
            String s3Key = fileUploader.upload(image, null);

            try {
                String presignedUrl = fileUploader.getPresignedUrl(s3Key);
                log.info(">>>> OCR Request Start for image: {}", s3Key);
                log.info(">>>> Generated Presigned URL: {}", presignedUrl); // URL 확인용 로그

                OcrRequestDto ocrRequest = OcrRequestDto.builder()
                        .imageUrl(fileUploader.getPresignedUrl(s3Key))
                        .imageType("ORIGINAL")
                        .build();

                String responseBody = restClient.post()
                        .contentType(MediaType.APPLICATION_JSON)
                        .body(ocrRequest)
                        .exchange((request, response) -> {
                            if (response.getStatusCode().is4xxClientError()
                                    || response.getStatusCode().is5xxServerError()) {
                                log.error(">>>> OCR Server Error: status={}", response.getStatusCode());
                                throw new CustomException(ErrorCode.INTERNAL_SERVER_ERROR);
                            }

                            InputStream is = response.getBody();
                            byte[] bytes = is.readAllBytes();

                            return new String(bytes, StandardCharsets.UTF_8);
                        });

                log.info(">>>> OCR Request Success, response: {}", responseBody);

                JsonNode rootNode = null;
                if (responseBody != null && !responseBody.isEmpty()) {
                    rootNode = objectMapper.readTree(responseBody);
                }

                if (rootNode != null) {
                    JsonNode fields = rootNode.path("data").path("fields");

                    GifticonAnalysisResponseDto.OcrFields ocrFields = GifticonAnalysisResponseDto.OcrFields.builder()
                            .brandName(fields.path("brand_name").path("value").asText(null))
                            .productName(fields.path("product_name").path("value").asText(null))
                            .originalPrice(fields.path("original_price").path("value").asInt(0))
                            .expiryDate(fields.path("expiry_date").path("value").asText(null))
                            .gifticonType(fields.path("gifticon_type").path("value").asText(null))
                            .barcodeNumber(fields.path("barcode_number").path("value").asText(null))
                            .build();

                    List<String> needsReview = new ArrayList<>();
                    rootNode.path("data").path("needs_review").forEach(node -> needsReview.add(node.asText(null)));

                    results.add(GifticonAnalysisResponseDto.builder()
                            .imageUrl(fileUploader.getPresignedUrl(s3Key))
                            .fields(ocrFields)
                            .needsReview(needsReview)
                            .build());
                }
            } catch (Exception e) {
                log.error("OCR Analysis failed for image: {}, errorType: {}, message: {}", s3Key,
                        e.getClass().getName(), e.getMessage());
                e.printStackTrace(); // 디버깅용 스택 트레이스

                // 1. 모든 필드를 '검토 필요(needsReview)' 항목으로 추가
                // (프론트엔드에서 이 리스트를 보고 "아, 이 항목들을 입력받아야 하는구나"라고 판단하게 함)
                List<String> allFieldsNeeded = List.of(
                        "brandName",
                        "productName",
                        "originalPrice",
                        "expiryDate",
                        "gifticonType",
                        "barcodeNumber");

                // 2. 값은 모두 비어있는(null) 필드 객체 생성
                GifticonAnalysisResponseDto.OcrFields emptyFields = GifticonAnalysisResponseDto.OcrFields.builder()
                        .build();

                // 3. 결과 리스트에 추가 (이미지 URL은 유지하여 사용자가 원본을 보고 입력할 수 있게 함)
                results.add(GifticonAnalysisResponseDto.builder()
                        .imageUrl(fileUploader.getPresignedUrl(s3Key))
                        .fields(emptyFields)
                        .needsReview(allFieldsNeeded)
                        .build());
            }
        }

        return results;
    }

    /**
     * 이미지 업로드 헬퍼 메서드
     */
    private String uploadImage(MultipartFile image, Long userId, String type) {
        try {
            log.info("공유 {} 이미지 파일 업로드 시작: originalFilename={}, size={}, contentType={}",
                    type, image.getOriginalFilename(), image.getSize(), image.getContentType());
            String s3Key = fileUploader.upload(image, userId);
            log.info("공유 {} 이미지 파일 업로드 완료: s3Key={}", type, s3Key);
            return s3Key;
        } catch (Exception e) {
            log.error("공유 {} 이미지 업로드 중 오류 발생: {}", type, e.getMessage(), e);
            throw e;
        }
    }

    /**
     * 썸네일 업로드 헬퍼 메서드
     */
    private String uploadThumbnail(MultipartFile thumbnail, Long userId) {
        try {
            log.info("공유 썸네일 이미지 파일 업로드 시작: originalFilename={}, size={}, contentType={}",
                    thumbnail.getOriginalFilename(), thumbnail.getSize(), thumbnail.getContentType());
            String s3Key = fileUploader.upload(thumbnail, userId);
            log.info("공유 썸네일 이미지 파일 업로드 완료: s3Key={}", s3Key);
            return s3Key;
        } catch (Exception e) {
            log.error("공유 썸네일 이미지 업로드 중 오류 발생: {}", e.getMessage(), e);
            // 썸네일 업로드 실패해도 원본은 저장되므로 null 반환
            return null;
        }
    }

    @Override
    @Transactional
    public List<Long> registerGifticon(List<GifticonRegisterRequestDto> requests, Long userId, MultipartFile image,
            MultipartFile thumbnail) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new CustomException(ErrorCode.USER_NOT_FOUND));

        // 이미지와 썸네일은 먼저 한 번만 업로드 (여러 쿠폰 등록 시 첫 번째 쿠폰에만 사용)
        final String sharedS3Key = (image != null && !image.isEmpty()) ? uploadImage(image, userId, "원본") : null;

        final String sharedThumbnailS3Key = (thumbnail != null && !thumbnail.isEmpty())
                ? uploadThumbnail(thumbnail, userId)
                : null;

        // 각 쿠폰에 대해 등록 (첫 번째 쿠폰에만 이미지 연결)
        final AtomicBoolean isFirstRequest = new AtomicBoolean(true); // 첫 번째 요청인지 추적
        return requests.stream().map(request -> {
            // 필수 필드 검증
            if (request.getBrandName() == null || request.getBrandName().trim().isEmpty()) {
                log.warn("브랜드명이 없습니다.");
                throw new CustomException(ErrorCode.INVALID_INPUT_VALUE);
            }
            if (request.getProductName() == null || request.getProductName().trim().isEmpty()) {
                log.warn("상품명이 없습니다.");
                throw new CustomException(ErrorCode.INVALID_INPUT_VALUE);
            }
            if (request.getBarcodeNumber() == null || request.getBarcodeNumber().trim().isEmpty()) {
                log.warn("바코드 번호가 없습니다.");
                throw new CustomException(ErrorCode.INVALID_INPUT_VALUE);
            }
            if (request.getExpiryDate() == null) {
                log.warn("유효기간이 없습니다.");
                throw new CustomException(ErrorCode.INVALID_INPUT_VALUE);
            }
            if (request.getOriginalPrice() == null || request.getOriginalPrice() <= 0) {
                log.warn("원가가 없거나 0 이하입니다: {}", request.getOriginalPrice());
                throw new CustomException(ErrorCode.INVALID_INPUT_VALUE);
            }
            if (request.getType() == null) {
                log.warn("기프티콘 타입이 없습니다.");
                throw new CustomException(ErrorCode.INVALID_INPUT_VALUE);
            }

            if (request.getExpiryDate().isBefore(LocalDate.now())) {
                log.warn("과거 날짜: {}", request.getExpiryDate());
                throw new CustomException(ErrorCode.INVALID_INPUT_VALUE);
            }

            String s3Key = null;
            // 이미 업로드된 공유 이미지가 있으면 첫 번째 쿠폰에만 사용, 없으면 imageUrl 사용
            if (sharedS3Key != null && isFirstRequest.get()) {
                // 첫 번째 쿠폰에만 공유 이미지 사용
                s3Key = sharedS3Key;
                log.info("첫 번째 쿠폰에 공유 원본 이미지 사용: s3Key={}", s3Key);
                isFirstRequest.set(false); // 다음 요청부터는 이미지 사용 안 함
            } else if (request.getImageUrl() != null && !request.getImageUrl().trim().isEmpty()) {
                // imageUrl이 로컬 파일 경로가 아닌 경우에만 사용
                if (!request.getImageUrl().startsWith("file://")) {
                    log.info("이미지 URL에서 복사: {}", request.getImageUrl());
                    try {
                        s3Key = fileUploader.copyToPermanent(request.getImageUrl(), userId);
                    } catch (Exception e) {
                        log.error("이미지 URL 복사 중 오류 발생: {}", e.getMessage(), e);
                        throw e;
                    }
                } else {
                    log.warn("로컬 파일 경로는 무시됩니다: {}", request.getImageUrl());
                }
            } else {
                log.info("이미지가 없습니다. s3Key는 null로 유지됩니다.");
            }

            // 요청의 categoryName으로 카테고리 조회
            Category requestedCategory = null;
            if (request.getCategoryName() != null && !request.getCategoryName().isBlank()) {
                requestedCategory = categoryRepository.findByName(request.getCategoryName()).orElse(null);
            }

            // 브랜드 찾기 또는 생성
            final Category finalRequestedCategory = requestedCategory;
            Brand brand = brandRepository.findByName(request.getBrandName())
                    .orElseGet(() -> {
                        log.info("새 브랜드 생성: {}", request.getBrandName());
                        Category cat = finalRequestedCategory;
                        if (cat == null) {
                            cat = categoryRepository.findByName("기타")
                                    .orElseGet(() -> {
                                        log.info("기본 카테고리 '기타' 생성");
                                        Category newCategory = Category.builder()
                                                .name("기타")
                                                .displayOrder(999)
                                                .build();
                                        return categoryRepository.save(newCategory);
                                    });
                        }
                        Brand newBrand = Brand.builder()
                                .name(request.getBrandName())
                                .category(cat)
                                .build();
                        return brandRepository.save(newBrand);
                    });

            // 기존 브랜드의 카테고리가 요청과 다르면 업데이트
            if (requestedCategory != null && !requestedCategory.getId().equals(brand.getCategory().getId())) {
                log.info("브랜드 카테고리 변경: {} ({} → {})",
                        brand.getName(), brand.getCategory().getName(), requestedCategory.getName());
                brand.updateCategory(requestedCategory);
            }
            Category category = brand.getCategory();

            // 방 찾기 또는 생성
            Room room = null; // 기본값 null (기본 쿠폰함)
            if (request.getRoomId() != null) {
                // 지정된 방이 있는 경우 (공유 방 등록)
                // 1. 방 조회
                Room sharedRoom = roomRepository.findById(request.getRoomId())
                        .orElseThrow(() -> new CustomException(ErrorCode.ROOM_NOT_FOUND));

                // 2. 사용자가 해당 방의 멤버인지 확인
                if (!roomMemberRepository.existsByRoomIdAndUserId(sharedRoom.getId(), userId)) {
                    throw new CustomException(ErrorCode.ACCESS_DENIED);
                }

                // 3. 기본 방인지 확인 (기본 방에는 공유 불가)
                // if (Boolean.TRUE.equals(sharedRoom.getIsDefault())) {
                // throw new CustomException(ErrorCode.CANNOT_INVITE_TO_DEFAULT_ROOM);
                // } -> 이미 RoomService.join에서 막히므로 여기서는 멤버 확인만되면 공유방임. (하지만 확실히 하려면 체크)
                if (Boolean.TRUE.equals(sharedRoom.getIsDefault())) {
                    throw new CustomException(ErrorCode.INVALID_INPUT_VALUE); // 기본방 ID로 공유 등록 시도 시
                }

                room = sharedRoom;
            } else {
                // request.getRoomId()가 null인 경우, 사용자의 기본 Room 찾기 또는 생성
                room = roomMemberRepository.findAllByUserId(userId).stream()
                        .filter(rm -> Boolean.TRUE.equals(rm.getRoom().getIsDefault())) // 기본 방만 필터링
                        .findFirst()
                        .map(RoomMember::getRoom)
                        .orElseGet(() -> {
                            log.info("사용자 {}의 기본 Room 생성", userId);
                            // 기본 Room 생성
                            Room defaultRoom = Room.builder()
                                    .name(user.getName() + "의 쿠폰함")
                                    .roomCode(java.util.UUID.randomUUID().toString().substring(0, 8))
                                    .maxMembers(10)
                                    .owner(user)
                                    .isDefault(true) // 기본 방으로 설정
                                    .build();
                            Room savedRoom = roomRepository.save(defaultRoom);

                            // RoomMember 생성
                            RoomMember roomMember = RoomMember.builder()
                                    .room(savedRoom)
                                    .user(user)
                                    .role(RoomRole.OWNER)
                                    .build();
                            roomMemberRepository.save(roomMember);

                            return savedRoom;
                        });
            }

            Gifticon gifticon = Gifticon.builder()
                    .user(user)
                    .brand(brand)
                    .category(category)
                    .room(room)
                    .productName(request.getProductName())
                    .brandName(brand.getName())
                    .gifticonType(request.getType())
                    .originalPrice(request.getOriginalPrice())
                    .currentBalance(request.getOriginalPrice())
                    .expiryDate(request.getExpiryDate())
                    .barcodeNumber(request.getBarcodeNumber())
                    .status(GifticonStatus.NOT_USED)
                    // 자동판매 설정
                    .scheduledSaleDate(request.getScheduledSaleDate())
                    .plannedSalePrice(request.getPlannedSalePrice())
                    .build();
            Gifticon saved = gifticonRepository.save(gifticon);

            // 원본 이미지 저장
            if (s3Key != null) {
                GifticonImage gifticonImage = GifticonImage.builder()
                        .gifticon(saved)
                        .imageUrl(s3Key)
                        .s3Key(s3Key)
                        .imageType(ImageType.ORIGINAL)
                        .build();
                gifticonImageRepository.save(gifticonImage);
                log.info("원본 이미지 저장 완료: gifticonId={}, s3Key={}", saved.getId(), s3Key);
            } else {
                log.warn("원본 이미지가 저장되지 않음: gifticonId={}", saved.getId());
            }

            // 썸네일 이미지 저장 (이미 업로드된 공유 썸네일 사용 - 첫 번째 쿠폰에만)
            // sharedS3Key를 사용한 경우에만 썸네일도 사용 (첫 번째 쿠폰)
            boolean useThumbnail = (sharedS3Key != null && sharedS3Key.equals(s3Key));
            if (sharedThumbnailS3Key != null && useThumbnail) {
                // 첫 번째 쿠폰에만 공유 썸네일 사용
                try {
                    log.info("첫 번째 쿠폰에 공유 썸네일 이미지 사용: s3Key={}", sharedThumbnailS3Key);
                    GifticonImage thumbnailImage = GifticonImage.builder()
                            .gifticon(saved)
                            .imageUrl(sharedThumbnailS3Key)
                            .s3Key(sharedThumbnailS3Key)
                            .imageType(ImageType.THUMBNAIL)
                            .build();
                    gifticonImageRepository.save(thumbnailImage);
                    log.info("썸네일 이미지 저장 완료: gifticonId={}, s3Key={}", saved.getId(), sharedThumbnailS3Key);
                } catch (Exception e) {
                    log.error("썸네일 이미지 저장 중 오류 발생: {}", e.getMessage(), e);
                    // 썸네일 저장 실패해도 원본은 저장되므로 계속 진행
                }
            }

            return saved.getId();
        }).collect(Collectors.toList());
    }

    /**
     * 기프티콘 목록 조회(무한 스크롤/페이징 적용)
     * - Pageable: page(0부터), size(개수), sort(정렬) 정보를 담음
     */
    @Override
    public Page<GifticonListResponseDto> getMyGifticons(Long userId, GifticonSearchCondition condition,
            Pageable pageable) {

        // [위치 기반 필터링]
        if (condition.getLatitude() != null && condition.getLongitude() != null) {
            int radius = (condition.getRadius() != null) ? condition.getRadius().intValue() : 1000;
            List<Long> nearbyBrands = storeGeoService.getNearbyBrandIds(condition.getLatitude(),
                    condition.getLongitude(), radius);
            condition.setNearbyBrandIds(nearbyBrands);
        }

        // 사용완료 된 기프티콘을 보여준다면 => 미사용, 사용중 기프티콘이 먼저 나오도록 함.
        if (!Boolean.TRUE.equals(condition.getExcludeUsed())) {
            Sort statusSort = Sort.by(Sort.Order.asc("statusOrder"));

            Sort finalSort = statusSort.and(pageable.getSort());

            pageable = PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(), finalSort);
        }

        // 사용자가 속한 공유 방 ID 목록 조회 (기본 방 제외)
        List<Long> sharedRoomIds = roomMemberRepository.findAllByUserId(userId).stream()
                .map(RoomMember::getRoom)
                .filter(r -> !Boolean.TRUE.equals(r.getIsDefault())) // 기본 방 제외
                .map(Room::getId)
                .toList();

        Specification<Gifticon> specification = GifticonSpecification.search(userId, sharedRoomIds, condition);

        Page<Gifticon> gifticonPage = gifticonRepository.findAll(specification, pageable);
        if (gifticonPage.isEmpty()) {
            return Page.empty(pageable);
        }

        List<Long> gifticonIds = gifticonPage.getContent().stream()
                .map(Gifticon::getId)
                .toList();

        // THUMBNAIL 이미지 먼저 조회
        Map<Long, String> thumbnailMap = gifticonImageRepository.findAllByGifticonIdIn(gifticonIds, ImageType.THUMBNAIL)
                .stream()
                .filter(img -> img.getS3Key() != null && !img.getS3Key().isEmpty())
                .collect(Collectors.toMap(
                        img -> img.getGifticon().getId(),
                        img -> fileUploader.getPresignedUrl(img.getS3Key()),
                        (existing, replacement) -> existing));

        // THUMBNAIL이 없는 경우 ORIGINAL 이미지 사용
        Map<Long, String> originalMap = gifticonImageRepository.findAllByGifticonIdIn(gifticonIds, ImageType.ORIGINAL)
                .stream()
                .filter(img -> img.getS3Key() != null && !img.getS3Key().isEmpty())
                .filter(img -> !thumbnailMap.containsKey(img.getGifticon().getId())) // THUMBNAIL이 없는 경우만
                .collect(Collectors.toMap(
                        img -> img.getGifticon().getId(),
                        img -> fileUploader.getPresignedUrl(img.getS3Key()),
                        (existing, replacement) -> existing));

        // 두 맵을 합치기 (THUMBNAIL 우선)
        Map<Long, String> imageMap = new HashMap<>(thumbnailMap);
        imageMap.putAll(originalMap);

        return gifticonPage.map(g -> GifticonListResponseDto.builder()
                .gifticonId(g.getId())
                .brandName(g.getBrand().getName())
                .productName(g.getProductName())
                .barcodeNumber(g.getBarcodeNumber())
                .expiryDate(g.getExpiryDate())
                .status(g.getStatus())
                .imageUrl(imageMap.getOrDefault(g.getId(), null))
                .originalPrice(g.getOriginalPrice())
                .isOwner(g.getUser().getId().equals(userId))
                .roomId(g.getRoom() != null && !Boolean.TRUE.equals(g.getRoom().getIsDefault()) ? g.getRoom().getId()
                        : null)
                .roomName(g.getRoom() != null ? g.getRoom().getName() : "기본 쿠폰함")
                .scheduledSaleDate(g.getScheduledSaleDate())
                .plannedSalePrice(g.getPlannedSalePrice())
                .build());
    }

    /**
     * 기프티콘 상세조회
     */
    @Override
    public GifticonDetailResponseDto getGifticonDetail(Long gifticonId, Long userId) {
        Gifticon gifticon = gifticonRepository.findById(gifticonId)
                .orElseThrow(() -> new CustomException(ErrorCode.GIFTICON_NOT_FOUND));

        if (gifticon.isDeleted()) {
            throw new CustomException(ErrorCode.GIFTICON_NOT_FOUND);
        }

        // 권한 확인: 해당 기프티콘이 속한 방의 멤버여야 함
        if (!roomMemberRepository.existsByRoomIdAndUserId(gifticon.getRoom().getId(), userId)) {
            throw new CustomException(ErrorCode.ACCESS_DENIED);
        }

        // 썸네일 이미지 조회
        String thumbnailS3Key = gifticonImageRepository.findByGifticonIdAndImageType(gifticonId, ImageType.THUMBNAIL)
                .map(GifticonImage::getS3Key)
                .filter(key -> key != null && !key.isEmpty())
                .orElse(null);

        // 원본 이미지 조회
        String originalS3Key = gifticonImageRepository.findByGifticonIdAndImageType(gifticonId, ImageType.ORIGINAL)
                .map(GifticonImage::getS3Key)
                .filter(key -> key != null && !key.isEmpty())
                .orElse(null);

        List<GifticonUsageLogResponseDto> useLogs = new ArrayList<>();
        if (gifticon.getGifticonType() == GifticonType.PREPAID) {
            useLogs = gifticonUsageLogRepository.findByGifticonIdAndIsCanceledFalseOrderByCreatedAtDesc(gifticonId)
                    .stream()
                    .map(l -> GifticonUsageLogResponseDto.builder()
                            .logId(l.getId())
                            .usedAmount(l.getUsedAmount())
                            .usedAt(l.getCreatedAt())
                            .userName(l.getUserName())
                            .build())
                    .toList();
        }

        return GifticonDetailResponseDto.builder()
                .gifticonId(gifticon.getId())
                .brandName(gifticon.getBrand().getName())
                .productName(gifticon.getProductName())
                .barcodeNumber(gifticon.getBarcodeNumber())
                .expiryDate(gifticon.getExpiryDate())
                .status(gifticon.getStatus())
                .originalPrice(gifticon.getOriginalPrice())
                .currentBalance(gifticon.getCurrentBalance())
                .categoryName(gifticon.getCategory().getName())
                .imageUrl(originalS3Key != null ? fileUploader.getPresignedUrl(originalS3Key) : null)
                .thumbnailUrl(thumbnailS3Key != null ? fileUploader.getPresignedUrl(thumbnailS3Key) : null)
                .gifticonType(gifticon.getGifticonType())
                .scheduledSaleDate(gifticon.getScheduledSaleDate())
                .plannedSalePrice(gifticon.getPlannedSalePrice())
                .histories(useLogs)
                .isOwner(gifticon.getUser().getId().equals(userId))
                .roomId(gifticon.getRoom() != null && !Boolean.TRUE.equals(gifticon.getRoom().getIsDefault())
                        ? gifticon.getRoom().getId()
                        : null)
                .roomName(gifticon.getRoom() != null ? gifticon.getRoom().getName() : "기본 쿠폰함")
                .build();
    }

    /**
     * 기프티콘 잘못 입력된 정보 수정
     */
    @Override
    @Transactional
    public Long updateGifticon(Long gifticonId, Long userId, GifticonUpdateRequestDto request, MultipartFile image,
            MultipartFile thumbnail) {
        Gifticon gifticon = gifticonRepository.findById(gifticonId)
                .orElseThrow(() -> new CustomException(ErrorCode.GIFTICON_NOT_FOUND));

        if (gifticon.isDeleted()) {
            throw new CustomException(ErrorCode.GIFTICON_NOT_FOUND);
        }

        if (!gifticon.getUser().getId().equals(userId)) {
            throw new CustomException(ErrorCode.FORBIDDEN_USER);
        }

        Brand brand = brandRepository.findByName(request.getBrandName())
                .orElseThrow(() -> new CustomException(ErrorCode.INVALID_INPUT_VALUE));
        Category category = brand.getCategory();

        gifticon.updateInformation(brand, category, request.getProductName(), request.getExpiryDate(),
                request.getOriginalPrice());
        
        // 바코드 번호 업데이트
        if (request.getBarcodeNumber() != null && !request.getBarcodeNumber().trim().isEmpty()) {
            gifticon.updateBarcodeNumber(request.getBarcodeNumber());
        }

        // 자동판매 설정 업데이트
        gifticon.updateAutoSaleSetting(
                request.getScheduledSaleDate(),
                request.getPlannedSalePrice());

        // 방 이동 (roomId가 있는 경우)
        if (request.getRoomId() != null && !request.getRoomId().equals(gifticon.getRoom().getId())) {
            Room newRoom = roomRepository.findById(request.getRoomId())
                    .orElseThrow(() -> new CustomException(ErrorCode.ROOM_NOT_FOUND));

            // 이동하려는 방에 대한 접근 권한 확인
            if (!roomMemberRepository.existsByRoomIdAndUserId(newRoom.getId(), userId)) {
                throw new CustomException(ErrorCode.ACCESS_DENIED);
            }

            // 기본 방으로 이동하는 것은 가능 (내 기본 방)
            // 다른 사람의 기본 방에는 멤버가 아니므로 위에서 걸러짐

            gifticon.updateRoom(newRoom);
            log.info("기프티콘 방 이동: {} -> {}", gifticon.getRoom().getId(), newRoom.getId());
        }

        // 원본 이미지 업데이트
        if (image != null && !image.isEmpty()) {
            try {
                log.info("기프티콘 수정 - 원본 이미지 파일 업로드 시작: originalFilename={}, size={}, contentType={}",
                        image.getOriginalFilename(), image.getSize(), image.getContentType());
                String s3Key = fileUploader.upload(image, userId);
                log.info("기프티콘 수정 - 원본 이미지 파일 업로드 완료: s3Key={}", s3Key);

                // 기존 원본 이미지 삭제
                gifticonImageRepository.findByGifticonIdAndImageType(gifticonId, ImageType.ORIGINAL)
                        .ifPresent(gifticonImageRepository::delete);

                // 새 원본 이미지 저장
                GifticonImage gifticonImage = GifticonImage.builder()
                        .gifticon(gifticon)
                        .imageUrl(s3Key)
                        .s3Key(s3Key)
                        .imageType(ImageType.ORIGINAL)
                        .build();
                gifticonImageRepository.save(gifticonImage);
            } catch (Exception e) {
                log.error("기프티콘 수정 - 원본 이미지 업로드 중 오류 발생: {}", e.getMessage(), e);
                // 이미지 업로드 실패해도 다른 정보는 수정되므로 계속 진행
            }
        }

        // 썸네일 이미지 업데이트
        if (thumbnail != null && !thumbnail.isEmpty()) {
            try {
                log.info("기프티콘 수정 - 썸네일 이미지 파일 업로드 시작: originalFilename={}, size={}, contentType={}",
                        thumbnail.getOriginalFilename(), thumbnail.getSize(), thumbnail.getContentType());
                String thumbnailS3Key = fileUploader.upload(thumbnail, userId);
                log.info("기프티콘 수정 - 썸네일 이미지 파일 업로드 완료: s3Key={}", thumbnailS3Key);

                // 기존 썸네일 이미지 삭제
                gifticonImageRepository.findByGifticonIdAndImageType(gifticonId, ImageType.THUMBNAIL)
                        .ifPresent(gifticonImageRepository::delete);

                // 새 썸네일 이미지 저장
                GifticonImage thumbnailImage = GifticonImage.builder()
                        .gifticon(gifticon)
                        .imageUrl(thumbnailS3Key)
                        .s3Key(thumbnailS3Key)
                        .imageType(ImageType.THUMBNAIL)
                        .build();
                gifticonImageRepository.save(thumbnailImage);
            } catch (Exception e) {
                log.error("기프티콘 수정 - 썸네일 이미지 업로드 중 오류 발생: {}", e.getMessage(), e);
                // 썸네일 업로드 실패해도 다른 정보는 수정되므로 계속 진행
            }
        }

        return gifticon.getId();
    }

    @Override
    @Transactional
    public void deleteGifticon(Long gifticonId, Long userId) {
        Gifticon gifticon = gifticonRepository.findById(gifticonId)
                .orElseThrow(() -> new CustomException(ErrorCode.GIFTICON_NOT_FOUND));

        if (!gifticon.getUser().getId().equals(userId)) {
            throw new CustomException(ErrorCode.FORBIDDEN_USER);
        }

        if (gifticon.isDeleted()) {
            throw new CustomException(ErrorCode.ALREADY_DELETED);
        }

        // 판매글이 있으면 함께 삭제
        try {
            paymentClient.cancelSaleByGifticonId(gifticonId);
        } catch (Exception e) {
            log.warn("기프티콘 삭제 시 판매글 취소 실패 (무시하고 진행): gifticonId={}, reason={}",
                    gifticonId, e.getMessage());
        }

        gifticon.delete();
    }

    /**
     * 기프티콘 사용하기(금액권일 경우 부분 사용 가능해야함)
     */
    @Override
    @Transactional
    public Long useGifticon(Long gifticonId, Long userId, GifticonUseRequestDto request) {
        Gifticon gifticon = gifticonRepository.findById(gifticonId)
                .orElseThrow(() -> new CustomException(ErrorCode.GIFTICON_NOT_FOUND));

        if (gifticon.isDeleted()) {
            throw new CustomException(ErrorCode.GIFTICON_NOT_FOUND);
        }

        // 권한 확인: 해당 기프티콘이 속한 방의 멤버여야 함
        if (!roomMemberRepository.existsByRoomIdAndUserId(gifticon.getRoom().getId(), userId)) {
            throw new CustomException(ErrorCode.ACCESS_DENIED);
        }

        // 판매중인 기프티콘은 사용 불가
        if (paymentClient.isSaleExists(gifticonId)) {
            throw new CustomException(ErrorCode.GIFTICON_ON_SALE);
        }

        // 상품권이면 전액 사용, 금액권이면 프론트에서 넘어온 금액만큼 차감
        Integer amount = request.getAmount();
        if (gifticon.getGifticonType() == GifticonType.PRODUCT) {
            amount = gifticon.getOriginalPrice();
        }
        gifticon.use(amount);

        GifticonUsageLog useLog = GifticonUsageLog.builder()
                .gifticon(gifticon)
                .usedAmount(amount)
                .userName(userRepository.findUserNameById(userId))
                .balanceAfterUse(gifticon.getCurrentBalance())
                .build();
        gifticonUsageLogRepository.save(useLog);

        // 기프티콘이 완전히 사용되었으면 판매글도 취소
        if (gifticon.getStatus() == GifticonStatus.USED) {
            try {
                paymentClient.cancelSaleByGifticonId(gifticonId);
            } catch (Exception e) {
                log.warn("기프티콘 사용 후 판매글 취소 실패 (무시하고 진행): gifticonId={}, reason={}",
                        gifticonId, e.getMessage());
            }
        }

        return gifticon.getId();
    }

    /**
     * 기프티콘 사용 취소하기
     */
    @Override
    @Transactional
    public void cancelUseGifticon(Long logId, Long userId, boolean isProduct) {
        GifticonUsageLog useLog = null;
        if (isProduct) {
            Long gifticonId = logId;

            // 상품권 기프티콘이 아니라면 이력으로만 삭제해야함.
            Gifticon gifticon = gifticonRepository.findById(gifticonId)
                    .orElseThrow(() -> new CustomException(ErrorCode.GIFTICON_NOT_FOUND));

            if (gifticon.isDeleted()) {
                throw new CustomException(ErrorCode.GIFTICON_NOT_FOUND);
            }

            if (gifticon.getGifticonType() != GifticonType.PRODUCT) {
                throw new CustomException(ErrorCode.INVALID_INPUT_VALUE);
            }

            useLog = gifticonUsageLogRepository.findFirstByGifticonIdAndIsCanceledFalseOrderByCreatedAtDesc(gifticonId)
                    .orElseThrow(() -> new CustomException(ErrorCode.GIFTICON_NOT_FOUND));
            logId = useLog.getId();
        } else {
            useLog = gifticonUsageLogRepository.findById(logId)
                    .orElseThrow(() -> new CustomException(ErrorCode.USING_LOG_NOT_FOUND));
        }

        if (useLog.isCanceled()) {
            throw new CustomException(ErrorCode.ALREADY_CANCELED_LOG);
        }

        Gifticon gifticon = useLog.getGifticon();

        if (gifticon.isDeleted()) {
            throw new CustomException(ErrorCode.GIFTICON_NOT_FOUND);
        }

        if (!roomMemberRepository.existsByRoomIdAndUserId(gifticon.getRoom().getId(), userId)) {
            throw new CustomException(ErrorCode.ACCESS_DENIED);
        }

        gifticon.cancelUse(useLog.getUsedAmount());

        useLog.cancel();
    }

    /**
     * 기프티콘 사용 내역 변경하기(금액 수정)
     */
    @Override
    @Transactional
    public void updateUsageLog(Long logId, Long userId, GifticonLogUpdateRequestDto request) {
        GifticonUsageLog useLog = gifticonUsageLogRepository.findById(logId)
                .orElseThrow(() -> new CustomException(ErrorCode.USING_LOG_NOT_FOUND));

        if (useLog.isCanceled()) {
            throw new CustomException(ErrorCode.ALREADY_CANCELED_LOG);
        }

        Gifticon gifticon = useLog.getGifticon();

        if (!roomMemberRepository.existsByRoomIdAndUserId(gifticon.getRoom().getId(), userId)) {
            throw new CustomException(ErrorCode.ACCESS_DENIED);
        }

        Integer oldAmount = useLog.getUsedAmount();
        Integer newAmount = request.getNewAmount();

        if (oldAmount.equals(newAmount))
            return;

        gifticon.updateUsageAmount(oldAmount, newAmount);
        useLog.updateAmount(newAmount, gifticon.getCurrentBalance());
    }

    /**
     * 자동판매 대상 기프티콘 조회 (알림 불필요 - 사용자가 직접 설정한 경우)
     * - 판매 예정일이 도래한 기프티콘
     */
    @Override
    public List<AutoSaleTargetResponseDto> getAutoSaleTargetsWithoutNotification() {
        List<Gifticon> gifticons = gifticonRepository.findAutoSaleTargetsWithoutNotification(
                LocalDate.now(), GifticonStatus.NOT_USED);

        return convertToAutoSaleTargetDtos(gifticons);
    }

    /**
     * 시스템 제안 대상 기프티콘 조회 (알림 필요 - 유효기간 1달 이내)
     * - 자동판매 미설정이면서 유효기간 1달 이내인 기프티콘
     */
    @Override
    public List<AutoSaleTargetResponseDto> getAutoSaleTargetsWithNotification() {
        LocalDate today = LocalDate.now();
        LocalDate oneMonthLater = today.plusMonths(1);

        List<Gifticon> gifticons = gifticonRepository.findAutoSaleTargetsWithNotification(
                today, oneMonthLater, GifticonStatus.NOT_USED);

        return convertToAutoSaleTargetDtos(gifticons);
    }

    /**
     * 자동판매 처리 완료 표시 (판매 등록 후 설정 초기화)
     */
    @Override
    @Transactional
    public void markAutoSaleProcessed(Long gifticonId) {
        Gifticon gifticon = gifticonRepository.findById(gifticonId)
                .orElseThrow(() -> new CustomException(ErrorCode.GIFTICON_NOT_FOUND));

        if (gifticon.isDeleted()) {
            throw new CustomException(ErrorCode.GIFTICON_NOT_FOUND);
        }

        gifticon.clearAutoSaleSetting();
    }

    /**
     * 기프티콘 정보 일괄 조회 - 내부 서버 호출용
     * - Payment 서버에서 판매글 목록 조회 시 사용
     * - 인증/권한 체크 없이 ID 목록으로 조회
     */
    @Override
    public List<GifticonResponseDto> getGifticonsByIds(List<Long> gifticonIds) {
        if (gifticonIds == null || gifticonIds.isEmpty()) {
            return List.of();
        }

        List<Gifticon> gifticons = gifticonRepository.findAllById(gifticonIds);

        // 이미지 일괄 조회
        // THUMBNAIL 이미지 먼저 조회
        Map<Long, String> imageMap = gifticonImageRepository.findAllByGifticonIdIn(gifticonIds, ImageType.THUMBNAIL)
                .stream()
                .filter(img -> img.getS3Key() != null && !img.getS3Key().isEmpty())
                .collect(Collectors.toMap(
                        img -> img.getGifticon().getId(),
                        img -> fileUploader.getPresignedUrl(img.getS3Key()),
                        (existing, replacement) -> existing));

        return gifticons.stream()
                .map(g -> GifticonResponseDto.builder()
                        .gifticonId(g.getId())
                        .userId(g.getUser().getId())
                        .brandId(g.getBrand().getId()) // 브랜드 ID 추가
                        .brandName(g.getBrand().getName())
                        .productName(g.getProductName())
                        .barcodeNumber(g.getBarcodeNumber())
                        .expiryDate(g.getExpiryDate())
                        .status(g.getStatus())
                        .imageUrl(imageMap.getOrDefault(g.getId(), null))
                        .originalPrice(g.getOriginalPrice())
                        .currentBalance(g.getCurrentBalance())
                        .categoryName(g.getCategory().getName())
                        .gifticonType(g.getGifticonType())
                        .build())
                .collect(Collectors.toList());
    }

    /**
     * 기프티콘 상태 변경 (내부 API)
     * Payment 서버로부터 기프티콘 상태 변경 요청을 받아 처리합니다.
     * 판매 등록 시 ON_SALE, 판매 취소 시 NOT_USED 등으로 변경됩니다.
     * 
     * @param gifticonId 기프티콘 ID
     * @param status     변경할 상태
     */
    @Override
    @Transactional
    public void updateGifticonStatus(Long gifticonId, GifticonStatus status) {
        Gifticon gifticon = gifticonRepository.findById(gifticonId)
                .orElseThrow(() -> new CustomException(ErrorCode.GIFTICON_NOT_FOUND));

        if (gifticon.isDeleted()) {
            throw new CustomException(ErrorCode.GIFTICON_NOT_FOUND);
        }

        // 상태 변경
        // ON_SALE로 변경 시에는 scheduledSaleDate 초기화 (수동/자동 판매 등록 모두 해당)
        if (status == GifticonStatus.ON_SALE) {
            gifticon.clearAutoSaleSetting();
        }

        gifticon.changeStatus(status);
    }

    /**
     * 기프티콘 소유권 이전 (내부 API)
     * Payment 서버에서 구매 완료 시 호출됩니다.
     * 기프티콘의 소유자를 구매자로 변경하고, 구매자의 기본 방(Room)으로 기프티콘을 이동시킵니다.
     * 또한 상태를 NOT_USED로 초기화하여 바로 사용할 수 있게 합니다.
     * 
     * @param gifticonId 기프티콘 ID
     * @param newUserId  새로운 소유자(구매자) ID
     */
    @Override
    @Transactional
    public void transferGifticonOwnership(Long gifticonId, Long newUserId) {
        Gifticon gifticon = gifticonRepository.findById(gifticonId)
                .orElseThrow(() -> new CustomException(ErrorCode.GIFTICON_NOT_FOUND));

        if (gifticon.isDeleted()) {
            throw new CustomException(ErrorCode.GIFTICON_NOT_FOUND);
        }

        User newUser = userRepository.findById(newUserId)
                .orElseThrow(() -> new CustomException(ErrorCode.USER_NOT_FOUND));

        // 새 소유자의 기본 룸 찾기 (없으면 예외 처리, 일반적으로 회원가입 시 생성됨)
        Room newRoom = roomMemberRepository.findAllByUserId(newUserId).stream()
                .findFirst()
                .map(RoomMember::getRoom)
                .orElseThrow(() -> new CustomException(ErrorCode.ROOM_NOT_FOUND));

        gifticon.transferOwnership(newUser, newRoom);
    }

    /**
     * 판매 중인 기프티콘 목록 조회
     * 사용자가 현재 판매 중(ON_SALE)인 기프티콘 목록을 조회합니다.
     * '내 기프티콘' 목록에서는 제외되므로, 판매 내역을 별도로 확인하기 위해 제공됩니다.
     * 
     * @param userId   사용자 ID
     * @param pageable 페이징 정보
     * @return 판매 중인 기프티콘 목록 (이미지 포함)
     */
    @Override
    public Page<GifticonListResponseDto> getMySellingGifticons(Long userId, Pageable pageable) {
        Specification<Gifticon> spec = (root, query, cb) -> cb.and(
                cb.equal(root.get("user").get("id"), userId),
                cb.equal(root.get("status"), GifticonStatus.ON_SALE),
                cb.isFalse(root.get("isDeleted")));

        Page<Gifticon> gifticonPage = gifticonRepository.findAll(spec, pageable);

        if (gifticonPage.isEmpty()) {
            return Page.empty(pageable);
        }

        // 이미지 매핑 로직
        // todo: getMyGifticons와 중복되므로 추후 리팩토링 필요
        List<Long> gifticonIds = gifticonPage.getContent().stream().map(Gifticon::getId).toList();

        Map<Long, String> thumbnailMap = gifticonImageRepository.findAllByGifticonIdIn(gifticonIds, ImageType.THUMBNAIL)
                .stream()
                .filter(img -> img.getS3Key() != null && !img.getS3Key().isEmpty())
                .collect(Collectors.toMap(
                        img -> img.getGifticon().getId(),
                        img -> fileUploader.getPresignedUrl(img.getS3Key()),
                        (existing, replacement) -> existing));

        Map<Long, String> originalMap = gifticonImageRepository.findAllByGifticonIdIn(gifticonIds, ImageType.ORIGINAL)
                .stream()
                .filter(img -> img.getS3Key() != null && !img.getS3Key().isEmpty())
                .filter(img -> !thumbnailMap.containsKey(img.getGifticon().getId()))
                .collect(Collectors.toMap(
                        img -> img.getGifticon().getId(),
                        img -> fileUploader.getPresignedUrl(img.getS3Key()),
                        (existing, replacement) -> existing));

        Map<Long, String> imageMap = new HashMap<>(thumbnailMap);
        imageMap.putAll(originalMap);

        return gifticonPage.map(g -> GifticonListResponseDto.builder()
                .gifticonId(g.getId())
                .brandName(g.getBrand().getName())
                .productName(g.getProductName())
                .barcodeNumber(g.getBarcodeNumber())
                .expiryDate(g.getExpiryDate())
                .status(g.getStatus())
                .imageUrl(imageMap.getOrDefault(g.getId(), null))
                .originalPrice(g.getOriginalPrice())
                .build());
    }

    private List<AutoSaleTargetResponseDto> convertToAutoSaleTargetDtos(List<Gifticon> gifticons) {
        if (gifticons.isEmpty()) {
            return List.of();
        }

        List<Long> gifticonIds = gifticons.stream()
                .map(Gifticon::getId)
                .toList();

        Map<Long, String> imageMap = gifticonImageRepository.findAllByGifticonIdIn(gifticonIds, ImageType.ORIGINAL)
                .stream()
                .collect(Collectors.toMap(
                        img -> img.getGifticon().getId(),
                        GifticonImage::getImageUrl,
                        (existing, replacement) -> existing));

        return gifticons.stream()
                .map(g -> AutoSaleTargetResponseDto.from(g, imageMap.get(g.getId())))
                .toList();
    }

    /**
     * 유효기간 임박 알림 전송 (매일 오전 10시 스케줄링)
     */
    @Override
    @Transactional
    public void sendExpirationNotifications() {
        LocalDate today = LocalDate.now();
        List<LocalDate> targetDates = List.of(today.plusDays(7), today.plusDays(30));

        log.info("만료 임박 알림 전송 시작: targetDates={}", targetDates);

        // 30일 전, 7일 전인 기프티콘 조회
        List<Gifticon> expiringGifticons = gifticonRepository.findByExpiryDateInAndStatus(
                targetDates, GifticonStatus.NOT_USED);

        log.info("만료 임박 기프티콘 조회 결과: {}개", expiringGifticons.size());

        if (expiringGifticons.isEmpty()) {
            log.info("만료 임박 기프티콘 없음");
            return;
        }

        // 사용자별로 그룹화
        Map<Long, List<Gifticon>> gifticonsByUser = expiringGifticons.stream()
                .collect(Collectors.groupingBy(g -> g.getUser().getId()));

        log.info("만료 임박 알림 대상 사용자 수: {}명", gifticonsByUser.size());

        // 알림 전송
        int successCount = 0;
        int failCount = 0;
        
        for (Map.Entry<Long, List<Gifticon>> entry : gifticonsByUser.entrySet()) {
            Long userId = entry.getKey();
            List<Gifticon> gifticons = entry.getValue();
            int count = gifticons.size();
            
            // 가장 임박한 날짜 계산 (메시지 구체화를 위해)
            long minDaysLeft = gifticons.stream()
                    .mapToLong(g -> java.time.temporal.ChronoUnit.DAYS.between(today, g.getExpiryDate()))
                    .min()
                    .orElse(0);

            String summary;
            if (count == 1) {
                summary = String.format("기프티콘 유효기간이 %d일 남았습니다.", minDaysLeft);
            } else {
                summary = String.format("유효기간이 %d일 남은 기프티콘 외 %d개가 만료 임박했습니다.", minDaysLeft, count - 1);
            }

            try {
                log.info("만료 알림 전송 시도: userId={}, count={}, minDaysLeft={}, summary={}", 
                        userId, count, minDaysLeft, summary);
                fcmNotificationService.sendGifticonExpiryNotification(userId, summary);
                log.info("만료 알림 전송 완료: userId={}, count={}, minDaysLeft={}", userId, count, minDaysLeft);
                successCount++;
            } catch (Exception e) {
                log.error("만료 알림 전송 실패: userId={}, error={}", userId, e.getMessage(), e);
                failCount++;
            }
        }
        
        log.info("만료 임박 알림 전송 완료: 성공={}, 실패={}, 총 대상={}", 
                successCount, failCount, gifticonsByUser.size());
    }
}
