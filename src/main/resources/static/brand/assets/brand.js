/* Prometis brand site: 헤더(스크롤/모바일 메뉴), 섹션 등장 효과, 기능 페이지 섹션 내비, 문서, 영상 */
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

/* 영상: 절반 이상 보일 때만 무음으로 반복 재생한다. MP4 는 처음 재생할 때, 포스터는 화면 가까이 왔을 때 받는다 */
(function () {
    var videos = Array.prototype.slice.call(document.querySelectorAll('video[data-brand-video]'));
    if (!videos.length) return;
    var reduced = window.matchMedia('(prefers-reduced-motion: reduce)');

    function toggleOf(video) { return video.parentElement.querySelector('[data-video-toggle]'); }

    function refresh(video) {
        var label = video.paused ? '재생' : '일시정지';
        var button = toggleOf(video);
        button.textContent = label;
        button.setAttribute('aria-label', video.getAttribute('aria-label') + ' ' + label);
    }

    function showPoster(video) {
        if (video.dataset.poster) video.poster = video.dataset.poster;
    }

    function play(video) {
        if (!video.getAttribute('src')) video.src = video.dataset.src;
        // 자동재생이 막히면 포스터와 재생 버튼이 남는다
        video.play().catch(function () { refresh(video); });
    }

    videos.forEach(function (video) {
        video.muted = true;
        video.addEventListener('play', function () { refresh(video); });
        video.addEventListener('pause', function () { refresh(video); });
        // 받지 못한 영상은 paused 가 false 로 남는다. src 를 비워 포스터로 되돌리고 다시 재생할 수 있게 한다
        video.addEventListener('error', function () {
            if (!video.getAttribute('src')) return;
            video.removeAttribute('src');
            video.load();
            refresh(video);
        });
        var button = toggleOf(video);
        button.addEventListener('click', function () {
            if (video.paused) {
                video.dataset.user = 'play';
                play(video);
            } else {
                video.dataset.user = 'pause';
                video.pause();
            }
        });
        refresh(video);
        button.hidden = false;
    });

    if (!('IntersectionObserver' in window)) {
        videos.forEach(showPoster);
        return;
    }

    var near = new IntersectionObserver(function (entries) {
        entries.forEach(function (entry) {
            if (!entry.isIntersecting) return;
            showPoster(entry.target);
            near.unobserve(entry.target);
        });
    }, { rootMargin: '300px 0px' });

    var seen = new IntersectionObserver(function (entries) {
        entries.forEach(function (entry) {
            var video = entry.target;
            // 사용자가 멈춘 영상은 다시 보여도 그대로 두고, 동작 줄이기에서는 직접 재생한 영상만 잇는다
            if (entry.intersectionRatio < 0.5) video.pause();
            else if (video.dataset.user === 'play' || (!reduced.matches && video.dataset.user !== 'pause')) play(video);
        });
    }, { threshold: 0.5 });

    videos.forEach(function (video) {
        near.observe(video);
        seen.observe(video);
    });
})();
