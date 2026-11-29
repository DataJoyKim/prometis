/* Prometis brand site: 헤더(스크롤/모바일 메뉴), 섹션 등장 효과, 기능 페이지 섹션 내비 */
(function () {
    var root = document.documentElement;
    root.classList.add('js');

    var header = document.querySelector('.site-header');
    var toggle = document.querySelector('.nav-toggle');

    function onScroll() {
        if (header) header.classList.toggle('is-scrolled', window.scrollY > 4);
    }
    window.addEventListener('scroll', onScroll, { passive: true });
    onScroll();

    if (toggle && header) {
        toggle.addEventListener('click', function () {
            var open = header.classList.toggle('is-open');
            toggle.setAttribute('aria-expanded', open ? 'true' : 'false');
            toggle.setAttribute('aria-label', open ? '메뉴 닫기' : '메뉴 열기');
        });
        document.addEventListener('keydown', function (e) {
            if (e.key === 'Escape' && header.classList.contains('is-open')) {
                header.classList.remove('is-open');
                toggle.setAttribute('aria-expanded', 'false');
                toggle.focus();
            }
        });
    }

    // 등장 효과: IntersectionObserver 가 없으면 바로 보여준다
    var reveals = document.querySelectorAll('.reveal');
    if ('IntersectionObserver' in window) {
        var io = new IntersectionObserver(function (entries) {
            entries.forEach(function (entry) {
                if (entry.isIntersecting) {
                    entry.target.classList.add('is-visible');
                    io.unobserve(entry.target);
                }
            });
        }, { rootMargin: '0px 0px -8% 0px', threshold: 0.08 });
        reveals.forEach(function (el) { io.observe(el); });
    } else {
        reveals.forEach(function (el) { el.classList.add('is-visible'); });
    }

    // 기능 페이지: 지금 보고 있는 섹션을 상단 내비에 표시한다
    var featureLinks = document.querySelectorAll('.feature-nav a[href^="#"]');
    if (featureLinks.length && 'IntersectionObserver' in window) {
        var byId = {};
        featureLinks.forEach(function (a) { byId[a.getAttribute('href').slice(1)] = a; });
        var sectionObserver = new IntersectionObserver(function (entries) {
            entries.forEach(function (entry) {
                if (!entry.isIntersecting) return;
                featureLinks.forEach(function (a) { a.classList.remove('is-active'); });
                var link = byId[entry.target.id];
                if (link) {
                    link.classList.add('is-active');
                    link.scrollIntoView({ block: 'nearest', inline: 'nearest' });
                }
            });
        }, { rootMargin: '-45% 0px -50% 0px' });
        Object.keys(byId).forEach(function (id) {
            var section = document.getElementById(id);
            if (section) sectionObserver.observe(section);
        });
    }
})();

/* 문서: 좁은 화면의 목차 열기/닫기, 코드 블록 복사 버튼 */
(function () {
    var side = document.querySelector('.docs-side');
    var toggle = side && side.querySelector('.docs-menu-toggle');
    if (toggle) {
        toggle.addEventListener('click', function () {
            var open = side.classList.toggle('is-open');
            toggle.setAttribute('aria-expanded', open ? 'true' : 'false');
        });
    }

    document.querySelectorAll('.doc pre').forEach(function (pre) {
        var button = document.createElement('button');
        button.type = 'button';
        button.className = 'code-copy';
        button.textContent = '복사';
        button.addEventListener('click', function () {
            var code = pre.querySelector('code');
            var text = (code || pre).innerText;
            function done(label) {
                button.textContent = label;
                setTimeout(function () { button.textContent = '복사'; }, 1400);
            }
            if (navigator.clipboard && navigator.clipboard.writeText) {
                navigator.clipboard.writeText(text).then(function () { done('복사됨'); }, function () { done('복사 실패'); });
            } else {
                done('복사 실패');
            }
        });
        pre.appendChild(button);
    });
})();
