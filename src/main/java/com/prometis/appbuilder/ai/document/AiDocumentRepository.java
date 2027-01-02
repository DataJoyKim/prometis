package com.prometis.appbuilder.ai.document;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface AiDocumentRepository extends JpaRepository<AiDocument, Long> {
    List<AiDocument> findByConversationIdOrderById(Long conversationId);

    @Query("select new com.prometis.appbuilder.ai.document.AiDocument$Summary(d.id, d.fileName, d.textLength, d.notice)"
            + " from AiDocument d where d.conversationId = :conversationId order by d.id")
    List<AiDocument.Summary> findSummaries(@Param("conversationId") Long conversationId);

    long countByConversationId(Long conversationId);

    @Modifying
    @Query("delete from AiDocument d where d.id = :id and d.conversationId = :conversationId")
    int deleteOne(@Param("id") Long id, @Param("conversationId") Long conversationId);

    @Modifying
    @Query("delete from AiDocument d where d.conversationId = :conversationId")
    int deleteByConversationId(@Param("conversationId") Long conversationId);

    // 보관 기간 정리(AiConversationCleaner): 대화가 없어진 문서
    @Modifying
    @Query("delete from AiDocument d where not exists (select c.id from AiConversation c where c.id = d.conversationId)")
    int deleteOrphans();
}
