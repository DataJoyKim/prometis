package com.prometis.appbuilder.app.view.domain;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Builder
@Table(uniqueConstraints = {@UniqueConstraint(name="VIEW_OBJECT_CONTENT_UQ",columnNames={"applicationId","objectCode"})})
@Entity
public class ViewObjectContent {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false, length = 100)
    private String applicationId;
    @Column(nullable = false, length = 100)
    private String objectCode;

    @Lob
    @Column
    private String content;

    // 마지막 저장 시각. 이 컬럼이 생기기 전에 저장한 화면은 다시 저장할 때까지 null 이다
    @Column
    private LocalDateTime updatedAt;

    @PrePersist
    void onCreate() {
        if(updatedAt == null) updatedAt = LocalDateTime.now();
    }

    public void update(String content) {
        this.content = content;
        this.updatedAt = LocalDateTime.now();
    }
}
