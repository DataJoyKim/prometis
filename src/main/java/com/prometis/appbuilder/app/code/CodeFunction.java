package com.prometis.appbuilder.app.code;

import jakarta.persistence.*;
import lombok.*;

import java.util.regex.Pattern;

/**
 * 코드(CODE) 노드가 실행하는 JavaScript. SQL 쿼리처럼 애플리케이션마다 코드명(codeName)으로 등록해 두고,
 * 워크플로우의 코드 노드는 기능명(functionName)으로 이 코드명을 가리킨다. 그래서 여러 노드/워크플로우에서 같은 코드를 다시 쓸 수 있다.
 * 배포 DSL 은 {applicationId}/workflow/code/{codeName}/metadata.json + script.js 다.
 */
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Builder
@Table(uniqueConstraints = {@UniqueConstraint(name = "CODE_FUNCTION_UQ", columnNames = {"applicationId", "codeName"})})
@Entity
public class CodeFunction {
    // 배포 DSL 의 폴더명이 되므로 경로에 쓸 수 있는 글자만 받는다
    public static final Pattern NAME_PATTERN = Pattern.compile("^[A-Za-z][A-Za-z0-9_-]{0,99}$");

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 100)
    private String applicationId;

    @Column(nullable = false, length = 100)
    private String codeName;

    @Column(nullable = false, length = 200)
    private String displayName;

    @Lob
    @Basic(fetch = FetchType.LAZY)
    private String script;

    public static boolean isValidName(String codeName) {
        return codeName != null && NAME_PATTERN.matcher(codeName).matches();
    }

    public void update(String displayName, String script) {
        this.displayName = displayName;
        this.script = script;
    }
}
