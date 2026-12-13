package com.prometis.appbuilder.app.view;

import com.prometis.appbuilder.security.domain.AuthenticatedUser;
import com.prometis.appbuilder.security.domain.GrantedPermission;
import com.prometis.appbuilder.app.view.domain.Menu;
import com.prometis.appbuilder.app.view.dto.MenuDto;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class MenuService {
    private final MenuRepository menuRepository;
    private final MenuPermissionRepository menuPermissionRepository;

    public List<MenuDto> getMenuTree(String applicationId, String parentMenuCd) {
        Optional<Menu> parentMenu = menuRepository.findByApplicationIdAndMenuCd(applicationId, parentMenuCd);
        if(parentMenu.isEmpty()) {
            // 이 애플리케이션에 없는 메뉴코드면 보여줄 하위 메뉴가 없다.
            return new ArrayList<>();
        }

        List<Menu> menuList = menuRepository.findAllTree(applicationId, parentMenu.get());

        menuList.forEach(Menu::processing);

        return MenuDto.of(menuList, applicationId);
    }

    public List<MenuDto> getMenuRoot(String applicationId, AuthenticatedUser user) {
        List<Menu> menuList = permittedMenus(applicationId, user);

        menuList.forEach(Menu::processing);

        return MenuDto.of(menuList, applicationId);
    }

    /**
     * pages/index 상단 네비바 메뉴: 레이아웃에서 고른 메뉴 중 상위(root) 메뉴이면서 사용자가 권한을 가진 것만, 메뉴 순서(orderNum)대로.
     * 하위 메뉴는 담지 않는다 (누르면 사이드바가 /api/menu/tree 로 불러온다)
     */
    public List<MenuDto.NavbarMenu> getNavbarMenus(String applicationId, List<String> selectedMenuCds, AuthenticatedUser user) {
        if(selectedMenuCds == null || selectedMenuCds.isEmpty()) {
            return new ArrayList<>();
        }

        Set<String> selected = new HashSet<>(selectedMenuCds);

        return permittedMenus(applicationId, user).stream()
                .filter(menu -> menu.getParentMenu() == null)
                .filter(menu -> selected.contains(menu.getMenuCd()))
                .sorted(Comparator.comparing(Menu::getOrderNum, Comparator.nullsLast(Comparator.naturalOrder())))
                .map(menu -> new MenuDto.NavbarMenu(menu.getMenuCd(), menu.getMenuNm()))
                .toList();
    }

    // 사용자가 가진 권한 중 하나라도 걸린 이 애플리케이션의 메뉴
    private List<Menu> permittedMenus(String applicationId, AuthenticatedUser user) {
        List<GrantedPermission> grantedPermissions = user.getGrantedPermissions();
        if(grantedPermissions == null || grantedPermissions.isEmpty()) {
            return new ArrayList<>();
        }

        // 권한이 여러 개면 같은 메뉴가 여러 번 걸릴 수 있어 한 번만 담는다(처음 나온 순서 유지).
        Map<Long, Menu> menus = new LinkedHashMap<>();
        for(GrantedPermission grantedPermission : grantedPermissions) {
            List<MenuPermission> menuPermissions =
                    menuPermissionRepository.findByPermissionCodeAndMenu_ApplicationId(grantedPermission.getRole(), applicationId);

            for(MenuPermission menuPermission : menuPermissions) {
                Menu menu = menuPermission.getMenu();
                menus.putIfAbsent(menu.getId(), menu);
            }
        }

        return new ArrayList<>(menus.values());
    }
}
