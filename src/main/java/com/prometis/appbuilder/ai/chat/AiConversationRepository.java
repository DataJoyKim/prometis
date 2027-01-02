package com.prometis.appbuilder.ai.chat;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface AiConversationRepository extends JpaRepository<AiConversation, Long> {
    Optional<AiConversation> findByApplicationIdAndObjectCodeAndUserId(String applicationId, String objectCode, Long userId);

    // 질문, 적용, 삭제가 겹치지 않게 대화 행을 잠근다
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from AiConversation c where c.id = :id")
    Optional<AiConversation> lock(@Param("id") Long id);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update AiConversation c set c.draft = :draft, c.usedDate = :today, c.lastUsedAt = :now where c.id = :id")
    int updateDraft(@Param("id") Long id, @Param("draft") String draft, @Param("today") LocalDate today, @Param("now") LocalDateTime now);

    default int updateDraft(Long id, String draft) {
        LocalDateTime now = LocalDateTime.now();
        return updateDraft(id, draft, now.toLocalDate(), now);
    }

    @Modifying
    @Query("update AiConversation c set c.lastUsedAt = :now where c.id = :id")
    int touch(@Param("id") Long id, @Param("now") LocalDateTime now);

    // 임시로 바꾸면 남은 시간을 지금부터 센다
    @Modifying
    @Query("update AiConversation c set c.temporary = :temporary, c.lastUsedAt = :now where c.id = :id")
    int changeTemporary(@Param("id") Long id, @Param("temporary") boolean temporary, @Param("now") LocalDateTime now);

    // "임시 대화만 허용" 인 애플리케이션에 남아 있는 보관 대화를 임시로 바꾼다. 바로 지워지지 않게 남은 시간은 지금부터 센다
    @Transactional
    @Modifying
    @Query("update AiConversation c set c.temporary = true, c.lastUsedAt = :now where (c.temporary is null or c.temporary = false)"
            + " and c.applicationId in (select s.applicationId from AiSetting s where s.temporaryOnly = true)")
    int enforceTemporaryOnly(@Param("now") LocalDateTime now);

    @Query("select c.id from AiConversation c where c.temporary = true and c.lastUsedAt < :before")
    List<Long> findExpiredTemporaryIds(@Param("before") LocalDateTime before);

    // 그 사이 다시 썼거나 답하는 중이면 지우지 않는다. 처리하던 서버가 꺼진 답(heartbeat 가 멈춤)은 답하는 중으로 보지 않는다
    @Modifying
    @Query("delete from AiConversation c where c.id = :id and c.temporary = true and c.lastUsedAt < :before and not exists ("
            + "select m.id from AiChatMessage m where m.conversationId = :id and m.status = 'RUNNING' and m.heartbeatAt > :alive)")
    int deleteExpiredTemporary(@Param("id") Long id, @Param("before") LocalDateTime before, @Param("alive") LocalDateTime alive);

    // 보관 기간 정리(AiConversationCleaner)
    @Modifying
    @Query("delete from AiConversation c where c.usedDate < :before")
    int deleteByDateBefore(@Param("before") LocalDate before);
}
