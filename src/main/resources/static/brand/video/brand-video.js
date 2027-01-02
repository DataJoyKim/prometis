(() => {
  const videos = [...document.querySelectorAll('video[data-brand-video]')];
  if (!videos.length) return;
  const reduced = matchMedia('(prefers-reduced-motion: reduce)');
  const label = (v) => {
    const b = v.parentElement.querySelector('[data-video-toggle]');
    const on = !v.paused;
    b.textContent = on ? '일시정지' : '재생';
    b.setAttribute('aria-label', `${v.getAttribute('aria-label')} ${on ? '일시정지' : '재생'}`);
  };
  const play = (v) => {
    if (!v.getAttribute('src')) v.src = v.dataset.src;
    v.play().catch(() => label(v)); // 자동재생이 막히면 포스터와 재생 버튼이 남는다
  };
  videos.forEach((v) => {
    v.muted = true;
    v.addEventListener('play', () => label(v));
    v.addEventListener('pause', () => label(v));
    const b = v.parentElement.querySelector('[data-video-toggle]');
    b.hidden = false;
    b.addEventListener('click', () => {
      if (v.paused) { v.dataset.user = 'play'; play(v); }
      else { v.dataset.user = 'pause'; v.pause(); }
    });
    label(v);
  });
  const near = new IntersectionObserver((es) => es.forEach((e) => {
    if (!e.isIntersecting) return;
    if (e.target.dataset.poster) e.target.poster = e.target.dataset.poster;
    near.unobserve(e.target);
  }), { rootMargin: '300px 0px' });
  const seen = new IntersectionObserver((es) => es.forEach(({ target: v, isIntersecting }) => {
    if (!isIntersecting) v.pause();
    else if (v.dataset.user === 'play' || (!reduced.matches && v.dataset.user !== 'pause')) play(v);
  }), { threshold: 0.5 });
  videos.forEach((v) => { near.observe(v); seen.observe(v); });
})();
