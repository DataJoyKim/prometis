package com.prometis.appbuilder.app.view.domain;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.*;
import lombok.*;

import java.util.List;

@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Builder
@Table(uniqueConstraints = {@UniqueConstraint(name="LAYOUT_UQ",columnNames={"applicationId"})})
@Entity
public class Layout {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 100)
    private String applicationId;

    @Column(length = 100)
    private String logoText;
    // pages/index 사이드바의 회사 선택 영역을 보여줄지
    @Column
    private Boolean useCompanySelect;
    @Column
    private Boolean useProfile;
    @Column
    private Boolean useLogo;
    @Column(length = 10)
    private String logoBackgroundColor;
    @Column(length = 10)
    private String logoTextColor;
    @Column(length = 100)
    private String logoLink;
    @Column(length = 100)
    private String logoImg;
    @Column(length = 100)
    private String layoutTitle;
    @Column(length = 100)
    private String homeObjectCode;
    // pages/index 의 <link rel="icon"> 경로
    @Column(length = 500)
    private String faviconPath;
    // 프로필 이미지 링크 /{applicationId}/image/{storageType}/#{userId}. #{userId} 는 로그인한 사용자ID로 바뀐다 (ImageService.resolveUserImageLink)
    @Column(length = 500)
    private String profileImg;
    // pages/index 의 프로필 이미지 크기(px, 가로세로 같음). 비어 있으면 AdminLTE 기본 크기
    @Column
    private Integer profileImgSize;
    // 애플리케이션 로그인 화면(/{applicationId}/login)의 로고 이미지 링크. 비어 있으면 애플리케이션 이름을 글자로 보여준다
    @Column(length = 500)
    private String loginImgLogoLink;
    // pages/index 상단 네비바에 보여줄 상위(root) 메뉴의 menuCd 목록, JSON 배열 문자열. 비어 있으면 네비바에 메뉴가 없다
    @Column(length = 4000)
    private String navbarMenuCds;

    private static final ObjectMapper JSON = new ObjectMapper();

    /** navbarMenuCds 를 목록으로. 비었거나 읽을 수 없으면 빈 목록 */
    public List<String> navbarMenuCdList() {
        if(navbarMenuCds == null || navbarMenuCds.isBlank()) {
            return List.of();
        }

        try {
            List<String> list = JSON.readValue(navbarMenuCds, new TypeReference<List<String>>() {});
            return list == null ? List.of() : list;
        }
        catch (JsonProcessingException e) {
            return List.of();
        }
    }

    /** 메뉴코드 목록을 저장 형식(JSON 배열)으로. 비어 있으면 null */
    public static String navbarMenuCdsOf(List<String> menuCds) {
        if(menuCds == null || menuCds.isEmpty()) {
            return null;
        }

        try {
            return JSON.writeValueAsString(menuCds);
        }
        catch (JsonProcessingException e) {
            throw new IllegalArgumentException(e);
        }
    }

    public void update(
            Boolean useCompanySelect,
            Boolean useProfile,
            Boolean useLogo,
            String logoText,
            String logoBackgroundColor,
            String logoTextColor,
            String logoLink,
            String logoImg,
            String layoutTitle,
            String homeObjectCode,
            String faviconPath,
            String profileImg,
            Integer profileImgSize,
            String loginImgLogoLink,
            String navbarMenuCds
    ) {
        this.useCompanySelect = useCompanySelect;
        this.useProfile = useProfile;
        this.useLogo = useLogo;
        this.logoText = logoText;
        this.logoBackgroundColor = logoBackgroundColor;
        this.logoTextColor = logoTextColor;
        this.logoLink = logoLink;
        this.logoImg = logoImg;
        this.layoutTitle = layoutTitle;
        this.homeObjectCode = homeObjectCode;
        this.faviconPath = faviconPath;
        this.profileImg = profileImg;
        this.profileImgSize = profileImgSize;
        this.loginImgLogoLink = loginImgLogoLink;
        this.navbarMenuCds = navbarMenuCds;
    }
}
