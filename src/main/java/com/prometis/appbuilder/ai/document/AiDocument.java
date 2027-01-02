package com.prometis.appbuilder.ai.document;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

/**
 * AI Chat 대화에 첨부한 문서에서 뽑은 글. 원본 파일은 저장하지 않는다. 대화가 지워지면 함께 지워진다.
 */
@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Table(indexes = @Index(name = "idx_ai_document_conversation", columnList = "conversationId"))
@Entity
public class AiDocument {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false, length = 100)
    private String applicationId;
    @Column(nullable = false)
    private Long conversationId;
    @Column(nullable = false, length = 255)
    private String fileName;
    // 마크다운 모양의 글. 쪽, 슬라이드, 시트, 제목은 # 으로 시작하는 줄이다
    @Lob
    @Column(nullable = false)
    private String content;
    @Column(nullable = false)
    private Integer textLength;
    // 다 읽지 못한 것 (그림, 너무 긴 뒷부분). 없으면 null
    @Column(length = 500)
    private String notice;
    @Column(nullable = false)
    private LocalDateTime createdAt;

    /** 목록에 보여줄 것. 본문은 크므로 빼고 읽는다 */
    public record Summary(Long id, String fileName, Integer textLength, String notice) {
    }
}
