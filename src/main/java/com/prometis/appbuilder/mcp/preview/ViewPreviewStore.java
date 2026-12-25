package com.prometis.appbuilder.mcp.preview;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.prometis.appbuilder.app.view.code.ObjectType;
import com.prometis.appbuilder.mcp.McpProperties;
import com.prometis.appbuilder.mcp.tool.McpToolException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.*;

/**
 * preview_view 가 만든 미리보기. DB(McpViewPreview)에 두므로 서버를 여러 대 띄워도 어느 서버에서나 열린다.
 * 화면 주소는 한 번만 열린다(DB 의 조건부 update 로 판정). 화면이 불러오는 정의(definition)는 화면을 연 뒤 유효 시간 안에서만 준다.
 * 지난 미리보기는 새로 만들 때와 매일 로그 정리(LogCleanupService) 때 지운다.
 */
@Component
@RequiredArgsConstructor
public class ViewPreviewStore {
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final TypeReference<LinkedHashMap<String, Object>> MAP = new TypeReference<>() {
    };

    private final McpViewPreviewRepository repository;
    private final McpProperties properties;
    private final ObjectMapper objectMapper;

    /**
     * 부르는 쪽이 읽기 전용 트랜잭션이어도 저장되도록 따로 트랜잭션을 연다.
     *
     * @return 미리보기 토큰 (URL 에 들어간다. DB 에는 해시만 남긴다)
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public Created put(ViewPreview.Draft draft) {
        LocalDateTime now = LocalDateTime.now();
        repository.deleteExpired(now);

        int perApplication = Math.max(1, properties.maxPreviews() / 10);
        if(repository.count() >= properties.maxPreviews() || repository.countByApplicationId(draft.applicationId()) >= perApplication) {
            throw new McpToolException("열려 있는 미리보기가 너무 많습니다. " + properties.previewTtlMinutes() + "분 뒤에 다시 만드세요.");
        }

        byte[] bytes = new byte[24];
        RANDOM.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        LocalDateTime expiresAt = now.plusMinutes(properties.previewTtlMinutes());
        repository.save(McpViewPreview.builder()
                .tokenHash(hash(token))
                .applicationId(draft.applicationId())
                .objectCode(draft.objectCode())
                .objectType(draft.type().name())
                .definition(draft.definition() == null ? null : write(draft.definition()))
                .source(draft.source())
                .workflowResponses(write(draft.workflowResponses() == null ? Map.of() : draft.workflowResponses()))
                .createdAt(now)
                .expiresAt(expiresAt)
                .build());
        return new Created(token, expiresAt);
    }

    public record Created(String token, LocalDateTime expiresAt) {
    }

    /** 화면 열기. 한 번만 성공한다 */
    @Transactional
    public Optional<ViewPreview> open(String token) {
        if(!isTokenShaped(token)) {
            return Optional.empty();
        }
        String tokenHash = hash(token);
        if(repository.markOpened(tokenHash, LocalDateTime.now()) != 1) {
            return Optional.empty();
        }
        return repository.findByTokenHash(tokenHash).map(this::toPreview);
    }

    /** 연 화면이 불러가는 정의 */
    @Transactional(readOnly = true)
    public Optional<ViewPreview> definition(String token) {
        if(!isTokenShaped(token)) {
            return Optional.empty();
        }
        LocalDateTime now = LocalDateTime.now();
        return repository.findByTokenHash(hash(token))
                .filter(preview -> preview.getOpenedAt() != null && preview.getExpiresAt().isAfter(now))
                .map(this::toPreview);
    }

    /** 유효 시간이 지난 미리보기를 지운다 */
    @Transactional
    public int deleteExpired() {
        return repository.deleteExpired(LocalDateTime.now());
    }

    private ViewPreview toPreview(McpViewPreview row) {
        return new ViewPreview(new ViewPreview.Draft(
                row.getApplicationId(),
                row.getObjectCode(),
                ObjectType.valueOf(row.getObjectType()),
                row.getDefinition() == null ? null : read(row.getDefinition()),
                row.getSource(),
                row.getWorkflowResponses() == null ? new LinkedHashMap<>() : read(row.getWorkflowResponses())),
                row.getExpiresAt());
    }

    private static boolean isTokenShaped(String token) {
        return token != null && token.length() <= 64 && token.matches("[A-Za-z0-9_-]+");
    }

    private String write(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        }
        catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    private Map<String, Object> read(String json) {
        try {
            return objectMapper.readValue(json, MAP);
        }
        catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    static String hash(String raw) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(raw.getBytes(StandardCharsets.UTF_8)));
        }
        catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
