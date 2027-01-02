package com.prometis.appbuilder.ai.chat;

import com.prometis.appbuilder.ai.AiProperties;
import com.prometis.appbuilder.ai.document.AiDocumentRepository;
import com.prometis.appbuilder.mcp.preview.ViewPreviewStore;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 보관 기간이 지난 AI Chat 대화와 초안, 첨부 문서를 지운다 (platform.ai 의 conversation-retention-days / temporary-retention).
 * 서버가 여러 대여도 각자 같은 조건으로 지우므로 결과는 같다.
 */
@Slf4j
@Service
public class AiConversationCleaner {
    /** 이 시간 동안 소식이 없는 답은 처리하던 서버가 꺼진 것으로 본다 */
    static final int STALE_SECONDS = 60;

    private final AiConversationRepository conversationRepository;
    private final AiChatMessageRepository messageRepository;
    private final AiDocumentRepository documentRepository;
    private final ViewPreviewStore previewStore;
    private final AiProperties properties;
    private final TransactionTemplate tx;

    public AiConversationCleaner(AiConversationRepository conversationRepository, AiChatMessageRepository messageRepository,
                                 AiDocumentRepository documentRepository,
                                 ViewPreviewStore previewStore, AiProperties properties, PlatformTransactionManager transactionManager) {
        this.conversationRepository = conversationRepository;
        this.messageRepository = messageRepository;
        this.documentRepository = documentRepository;
        this.previewStore = previewStore;
        this.properties = properties;
        this.tx = new TransactionTemplate(transactionManager);
    }

    @Scheduled(initialDelay = 60_000, fixedDelay = 60_000)
    public void scheduledCleanup() {
        try {
            cleanup(LocalDateTime.now());
            // 미리보기에도 초안 화면이 들어 있다
            previewStore.deleteExpired();
        }
        catch (RuntimeException e) {
            log.warn("지난 AI 대화를 정리하지 못했습니다: {}", e.toString());
        }
    }

    public void cleanup(LocalDateTime now) {
        conversationRepository.enforceTemporaryOnly(now);
        conversationRepository.findExpiredTemporaryIds(now.minus(properties.temporaryRetention())).forEach(id -> deleteExpired(id, now));

        // 오늘을 포함해 보관 일수 안의 것만 남긴다
        LocalDate keepFrom = now.toLocalDate().minusDays(properties.conversationRetentionDays() - 1L);
        tx.executeWithoutResult(status -> {
            messageRepository.deleteByDateBefore(keepFrom);
            conversationRepository.deleteByDateBefore(keepFrom);
            documentRepository.deleteOrphans();
        });
    }

    /** 정리 주기가 되기 전에 열었을 때도 지난 임시 대화는 보이지 않게 한다 */
    boolean deleteIfExpired(AiConversation conversation) {
        LocalDateTime now = LocalDateTime.now();
        return conversation.isTemporary() && conversation.getLastUsedAt() != null
                && conversation.getLastUsedAt().isBefore(now.minus(properties.temporaryRetention()))
                && deleteExpired(conversation.getId(), now);
    }

    private boolean deleteExpired(Long id, LocalDateTime now) {
        return Boolean.TRUE.equals(tx.execute(status -> {
            if(conversationRepository.deleteExpiredTemporary(id, now.minus(properties.temporaryRetention()), now.minusSeconds(STALE_SECONDS)) == 0) {
                return false;
            }
            messageRepository.deleteByConversationId(id);
            documentRepository.deleteByConversationId(id);
            return true;
        }));
    }
}
