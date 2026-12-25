# 메뉴와 사이트

## 메뉴

`view/menu/{menuCd}.json`. 최상위 메뉴(`parentMenuCd: null`)는 상단 바/사이드바 선택에, 하위 메뉴는 사이드바에 보인다.

```json
{
  "kind": "Menu", "version": 1,
  "menuCd": "EMP_MENU",
  "menuNm": "사원 관리",
  "parentMenuCd": "HR_ROOT",
  "orderNum": 1,
  "icon": "fas fa-users",
  "objectCode": "EMP_VIEW",
  "permissions": ["HR_USER"]
}
```

- `objectCode`: 열 화면 (폴더 역할 메뉴는 null). `permissions`: 메뉴를 볼 수 있는 권한 코드(`list_permissions`). 하나도 없으면 아무에게도 보이지 않는다. 메뉴에는 `VALID_PASS` 가 통하지 않는다.
- `icon`: Font Awesome 5 클래스. `orderNum` 은 같은 부모 안의 순서.
- 메뉴를 새로 만들 때 기존 메뉴 트리(`list_metadata(kind=Menu)`)에서 넣을 부모를 사용자에게 확인한다.

## 사이트

`view/site/site.json` 하나. 로고, 제목, 첫 화면(`homeObjectCode`), 상단 바 메뉴(`navbarMenuCds`) 등. 요청이 없으면 고치지 않는다.
