package com.prometis.appbuilder.ai.chat;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

public interface AiChatMessageRepository extends JpaRepository<AiChatMessage, Long> {
    List<AiChatMessage> findByConversationIdAndIdGreaterThanEqualOrderById(Long conversationId, Long id);

    boolean existsByConversationIdAndStatus(Long conversationId, String status);

    // 처리 중인 행만 고친다. 이미 끝난 것으로 바뀐 행을 되살리지 않는다
    @Modifying
    @Query("update AiChatMessage m set m.content = :content, m.steps = :steps, m.heartbeatAt = :now where m.id = :id and m.status = 'RUNNING'")
    int updateProgress(@Param("id") Long id, @Param("content") String content, @Param("steps") String steps, @Param("now") LocalDateTime now);

    @Modifying
    @Query("update AiChatMessage m set m.status = :status, m.content = :content, m.steps = :steps, m.scripts = :scripts, m.errorMessage = :error,"
            + " m.inputTokens = :inputTokens, m.outputTokens = :outputTokens where m.id = :id and m.status = 'RUNNING'")
    int finish(@Param("id") Long id, @Param("status") String status, @Param("content") String content, @Param("steps") String steps,
               @Param("scripts") String scripts, @Param("error") String error,
               @Param("inputTokens") Long inputTokens, @Param("outputTokens") Long outputTokens);

    // 처리하던 서버가 꺼져 RUNNING 으로 남은 행
    @Modifying
    @Query("update AiChatMessage m set m.status = 'FAILED', m.errorMessage = :error where m.conversationId = :conversationId and m.status = 'RUNNING' and m.heartbeatAt < :before")
    int failStale(@Param("conversationId") Long conversationId, @Param("before") LocalDateTime before, @Param("error") String error);

    @Modifying
    @Query("update AiChatMessage m set m.cancelRequested = true where m.conversationId = :conversationId and m.status = 'RUNNING'")
    int requestCancel(@Param("conversationId") Long conversationId);

    @Query("select m.id from AiChatMessage m where m.id in :ids and m.cancelRequested = true")
    List<Long> findCancelRequested(@Param("ids") List<Long> ids);

    @Modifying
    @Query("delete from AiChatMessage m where m.conversationId = :conversationId")
    int deleteByConversationId(@Param("conversationId") Long conversationId);

    // 보관 기간 정리(AiConversationCleaner)
    @Modifying
    @Query("delete from AiChatMessage m where m.createdDate < :before")
    int deleteByDateBefore(@Param("before") LocalDate before);
}
