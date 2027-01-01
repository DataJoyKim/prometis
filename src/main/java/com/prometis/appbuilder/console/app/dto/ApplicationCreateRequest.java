package com.prometis.appbuilder.console.app.dto;

import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@NoArgsConstructor
public class ApplicationCreateRequest {
    private String applicationId;
    private String name;
    private String description;
    // 애플리케이션과 함께 등록할 첫 회사. 사용자그룹은 회사별로 관리하므로 회사가 없으면 권한을 줄 수 없다
    private String companyCode;
    private String companyName;
}
