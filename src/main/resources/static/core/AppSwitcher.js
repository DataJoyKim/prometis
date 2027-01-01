/**
 * 상단 바의 애플리케이션 전환 드롭다운 (.app-switcher: 애플리케이션 콘솔 console/app/layout/navbar.html, 생성 화면 pages/index.html).
 * 처음 열 때 GET /api/my-applications/joined 로 가입된 애플리케이션 목록을 불러와 구글 앱 런처처럼 타일로 보여준다.
 * 콘솔에 들어갈 수 있는 애플리케이션(canAccessConsole)은 타일 오른쪽 위에 콘솔로 가는 버튼이 함께 나온다.
 * 타일과 아래쪽 링크를 누르면 새 탭으로 연다 (보고 있던 화면은 그대로 둔다).
 * jQuery + Bootstrap(dropdown) 뒤에 로드한다.
 */
(function($) {
    // /applications 화면(home/application-select.html)과 같은 색을 고른다
    const AVATAR_COLORS = ['#1a73e8', '#188038', '#d93025', '#e37400', '#9334e6', '#007b83', '#c5221f', '#185abc'];

    function colorOf(id) {
        let hash = 0;
        for(let i = 0; i < id.length; i++) {
            hash = (hash * 31 + id.charCodeAt(i)) | 0;
        }
        return AVATAR_COLORS[Math.abs(hash) % AVATAR_COLORS.length];
    }

    function initialOf(name) {
        const text = (name || '').trim();
        return text ? text.charAt(0).toUpperCase() : '?';
    }

    function render($switcher, data) {
        // 콘솔은 data-current-app 으로, 생성 화면(pages/index.html)은 주소에서 읽은 APPLICATION_ID(core/Application.js)로 현재 앱을 안다
        const current = $switcher.attr('data-current-app') || window.APPLICATION_ID;
        const $body = $switcher.find('.app-switcher-body').empty();
        const applications = (data && data.applications) || [];

        $switcher.find('.app-switcher-manage').toggle(!!(data && data.canManageApplications));

        if(applications.length === 0) {
            $body.append($('<div class="app-switcher-message">').text('가입된 애플리케이션이 없습니다.'));
            return;
        }

        const $grid = $('<div class="app-switcher-grid">');
        applications.forEach(function(app) {
            const id = app.applicationId;
            const $tile = $('<a class="app-switcher-tile">')
                .attr({href: '/' + encodeURIComponent(id), target: '_blank', rel: 'noopener'})
                .attr('title', app.description ? app.name + '\n' + app.description : app.name + ' (/' + id + ')')
                .toggleClass('current', id === current);

            $('<span class="app-switcher-avatar">')
                .css('background', colorOf(id))
                .text(initialOf(app.name))
                .appendTo($tile);
            $('<span class="app-switcher-name">').text(app.name || id).appendTo($tile);

            // 링크 안에 링크를 넣을 수 없어 타일과 콘솔 버튼을 나란히 두고 겹쳐 보이게 한다
            const $item = $('<div class="app-switcher-item">').append($tile);
            if(app.canAccessConsole) {
                $('<a class="app-switcher-console"><i class="fas fa-tools"></i></a>')
                    .attr({
                        href: '/' + encodeURIComponent(id) + '/console',
                        target: '_blank',
                        rel: 'noopener',
                        title: '콘솔 열기',
                        'aria-label': (app.name || id) + ' 콘솔 열기'
                    })
                    .appendTo($item);
            }
            $grid.append($item);
        });
        $body.append($grid);
    }

    $(function() {
        $('.app-switcher').each(function() {
            const $switcher = $(this);
            let loaded = false;

            $switcher.on('show.bs.dropdown', function() {
                if(loaded) {
                    return;
                }
                $.ajax({url: '/api/my-applications/joined', method: 'GET', dataType: 'json'})
                    .done(function(data) {
                        loaded = true;
                        render($switcher, data);
                    })
                    .fail(function(xhr) {
                        // 로그인 없이 열 수 있는 생성 화면에서는 401 이 온다
                        const message = xhr.status === 401 ? '로그인하면 애플리케이션 목록을 볼 수 있습니다.' : '목록을 불러오지 못했습니다.';
                        $switcher.find('.app-switcher-body').empty()
                            .append($('<div class="app-switcher-message">').text(message));
                    });
            });
        });
    });
})(jQuery);
