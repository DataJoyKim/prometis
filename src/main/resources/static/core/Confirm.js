/**
 * 콘솔 공통 확인 다이얼로그 (core/css/confirm.css). window.confirm() 대신 쓴다.
 *
 *   if (!(await App.confirm('삭제하시겠습니까?'))) return;
 *
 *   App.confirm({
 *       title: '저장소 연동을 해제할까요?',
 *       message: '저장된 토큰도 삭제됩니다.',
 *       confirmText: '해제',
 *       danger: true
 *   }).then(ok => { ... });
 *
 *   // 되돌릴 수 없는 일: requireText 와 똑같이 입력해야 확인 버튼이 켜진다
 *   await App.confirm({title: '삭제할까요?', message: '...', requireText: 'ehr', requireLabel: '애플리케이션ID를 입력하세요'});
 *
 * 문자열 하나만 주면 첫 줄이 제목, 나머지 줄이 설명이 된다. 삭제/지움/해제/중지/거절 같은 문구가 있으면
 * 자동으로 위험(빨간 버튼) 모양이 되고, 이때는 실수로 Enter 를 눌러도 지워지지 않게 [취소]에 먼저 포커스를 둔다.
 * Esc / 바깥 클릭 = 취소. 결과는 Promise<boolean>. 동시에 여러 번 부르면 차례로 하나씩 띄운다.
 * 글은 모두 text 로 넣으므로 HTML 이 해석되지 않는다.
 */
(function(window, $) {
    const DANGER_RE = /삭제|지워|지웁|지우|해제|중지|거절|버리|사라|초기화|덮어/;
    let queue = Promise.resolve();

    function normalize(input) {
        const opt = (typeof input === 'object' && input !== null) ? Object.assign({}, input) : {message: String(input == null ? '' : input)};

        if (!opt.title) {
            const text = String(opt.message || '');
            const nl = text.indexOf('\n');
            opt.title = nl < 0 ? text : text.slice(0, nl);
            opt.message = nl < 0 ? '' : text.slice(nl + 1);
        }

        const all = (opt.title || '') + ' ' + (opt.message || '');
        if (opt.danger === undefined) {
            opt.danger = DANGER_RE.test(all);
        }
        if (!opt.confirmText) {
            opt.confirmText = opt.danger && /삭제/.test(all) ? '삭제' : '확인';
        }
        opt.cancelText = opt.cancelText || '취소';
        return opt;
    }

    function open(opt) {
        return new Promise(function(resolve) {
            const previousFocus = document.activeElement;
            const $dialog = $(`
                <div class="app-confirm-backdrop">
                    <div class="app-confirm" role="alertdialog" aria-modal="true">
                        <div class="app-confirm-head">
                            <span class="app-confirm-icon"><i></i></span>
                            <div class="app-confirm-text">
                                <div class="app-confirm-title"></div>
                                <div class="app-confirm-message"></div>
                            </div>
                        </div>
                        <label class="app-confirm-require">
                            <span class="app-confirm-require-label"></span>
                            <input type="text" class="app-confirm-require-input" autocomplete="off" autocapitalize="off" spellcheck="false">
                        </label>
                        <div class="app-confirm-actions">
                            <button type="button" class="app-confirm-btn app-confirm-cancel"></button>
                            <button type="button" class="app-confirm-btn app-confirm-ok"></button>
                        </div>
                    </div>
                </div>
            `);

            const id = 'app-confirm-' + Date.now();
            $dialog.find('.app-confirm').attr({'aria-labelledby': id + '-t', 'aria-describedby': id + '-m'})
                .toggleClass('is-danger', !!opt.danger);
            $dialog.find('.app-confirm-icon i').attr('class', opt.danger ? 'fas fa-exclamation-triangle' : 'fas fa-question');
            $dialog.find('.app-confirm-title').attr('id', id + '-t').text(opt.title);
            $dialog.find('.app-confirm-message').attr('id', id + '-m').text(opt.message || '').toggle(!!opt.message);
            $dialog.find('.app-confirm-cancel').text(opt.cancelText);
            $dialog.find('.app-confirm-ok').text(opt.confirmText);

            const $ok = $dialog.find('.app-confirm-ok');
            const $require = $dialog.find('.app-confirm-require-input');
            if (opt.requireText) {
                const matches = function() { return $require.val().trim() === opt.requireText; };
                $dialog.find('.app-confirm-require-label').text(opt.requireLabel || "계속하려면 '" + opt.requireText + "' 를 입력하세요");
                $require.attr('placeholder', opt.requireText);
                $ok.prop('disabled', true);
                $require.on('input', function() { $ok.prop('disabled', !matches()); });
                $require.on('keydown', function(e) {
                    if (e.key === 'Enter') {
                        e.preventDefault();
                        if (matches()) close(true);
                    }
                });
            }
            else {
                $dialog.find('.app-confirm-require').remove();
            }

            let closed = false;
            const close = function(result) {
                if (closed) return;
                closed = true;
                $(document).off('keydown.appConfirm');
                $dialog.removeClass('is-visible');
                // 바로 결과를 넘긴다: 확인 뒤 window.open 같은 동작이 클릭 직후(사용자 동작 안)에 실행되도록
                resolve(result);
                setTimeout(function() {
                    $dialog.remove();
                    if (previousFocus && previousFocus.focus && document.contains(previousFocus)) {
                        try { previousFocus.focus({preventScroll: true}); } catch (e) {}
                    }
                }, 160);
            };

            $dialog.find('.app-confirm-cancel').on('click', function() { close(false); });
            $dialog.find('.app-confirm-ok').on('click', function() { close(true); });
            // 부트스트랩 모달이 떠 있으면 document 의 focusin 에서 포커스를 모달로 되돌려 버리므로 여기서 막는다
            $dialog.on('focusin', function(e) { e.stopPropagation(); });
            $dialog.on('mousedown', function(e) {
                if (e.target === $dialog[0]) close(false);
            });

            // 다이얼로그 안에서만 Tab 이 돌게 하고, Esc 는 취소
            $(document).on('keydown.appConfirm', function(e) {
                if (e.key === 'Escape') {
                    e.preventDefault();
                    e.stopPropagation();
                    close(false);
                }
                else if (e.key === 'Tab') {
                    const $buttons = $dialog.find('button:not(:disabled), input');
                    const first = $buttons[0], last = $buttons[$buttons.length - 1];
                    if (e.shiftKey && document.activeElement === first) { e.preventDefault(); last.focus(); }
                    else if (!e.shiftKey && document.activeElement === last) { e.preventDefault(); first.focus(); }
                    else if (!$dialog[0].contains(document.activeElement)) { e.preventDefault(); first.focus(); }
                }
            });

            $('body').append($dialog);
            requestAnimationFrame(function() {
                $dialog.addClass('is-visible');
            });
            $dialog.find(opt.requireText ? '.app-confirm-require-input' : opt.danger ? '.app-confirm-cancel' : '.app-confirm-ok')[0].focus();
        });
    }

    function confirmDialog(input) {
        const opt = normalize(input);
        const result = queue.then(function() { return open(opt); });
        queue = result.catch(function() {});
        return result;
    }

    window.App = window.App || {};
    window.App.confirm = confirmDialog;
})(window, jQuery);
