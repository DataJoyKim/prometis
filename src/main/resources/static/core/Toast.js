/**
 * 콘솔 공통 토스트 알림 (core/css/toast.css). alert() 대신 화면 오른쪽 아래에 잠깐 떴다 사라진다.
 *
 *   App.toast.success('저장했습니다');
 *   App.toast.error('연결 실패', '상세 메시지');
 *   App.toast.fromError(xhr, '저장하지 못했습니다');      // ajax 실패 응답에서 메시지를 꺼내 보여준다
 *
 *   // 진행 중 → 결과로 바뀌는 토스트 (같은 자리에서 내용만 바뀐다)
 *   const t = App.toast.loading('연결 확인 중');
 *   t.success('연결 성공');   // 또는 t.error(...), t.info(...), t.close()
 *
 *   // 버튼을 잠시 비활성화하고 아이콘을 스피너로 바꾼다. 반환된 함수로 되돌린다
 *   const done = App.toast.busyButton(buttonEl);  ...  done();
 *
 * 성공/안내는 4초, 경고는 6초, 실패는 8초 뒤 닫힌다(마우스를 올리면 멈춤). 실패 상세처럼 긴 글은
 * 세 줄까지만 보이고 클릭하면 펼쳐진다. 글은 모두 text 로 넣으므로 HTML 이 해석되지 않는다.
 */
(function(window, $) {
    const DURATION = {success: 4000, info: 4000, warning: 6000, error: 8000, loading: 0};
    const ICON = {
        success: 'fas fa-check',
        info: 'fas fa-info',
        warning: 'fas fa-exclamation',
        error: 'fas fa-times',
        loading: 'fas fa-circle-notch fa-spin'
    };
    const MAX_TOASTS = 5;

    function region() {
        let $region = $('#app-toast-region');
        if (!$region.length) {
            $region = $('<div id="app-toast-region" class="app-toast-region" aria-live="polite" aria-relevant="additions"></div>');
            $('body').append($region);
        }
        return $region;
    }

    class ToastHandle {
        constructor(type, title, message) {
            this.$el = $(`
                <div class="app-toast" role="status">
                    <span class="app-toast-icon"><i></i></span>
                    <div class="app-toast-body">
                        <div class="app-toast-title"></div>
                        <div class="app-toast-message"></div>
                    </div>
                    <button type="button" class="app-toast-close" aria-label="닫기"><i class="fas fa-times"></i></button>
                    <span class="app-toast-progress"></span>
                </div>
            `);

            this.timer = null;
            this.remaining = 0;
            this.startedAt = 0;

            this.$el.find('.app-toast-close').on('click', () => this.close());
            this.$el.find('.app-toast-message').on('click', (e) => {
                $(e.currentTarget).toggleClass('is-expanded');
            });
            this.$el.on('mouseenter', () => this.pause()).on('mouseleave', () => this.resume());

            const $region = region();
            $region.append(this.$el);

            // 너무 많이 쌓이면 오래된 것부터 닫는다
            const $all = $region.children('.app-toast:not(.is-leaving)');
            if ($all.length > MAX_TOASTS) {
                $all.first().data('toast').close();
            }
            this.$el.data('toast', this);

            this.set(type, title, message);

            // 다음 프레임에 클래스를 붙여야 등장 애니메이션이 돈다
            requestAnimationFrame(() => this.$el.addClass('is-visible'));
        }

        set(type, title, message) {
            this.type = type;
            this.$el.attr('class', 'app-toast is-' + type + (this.$el.hasClass('is-visible') ? ' is-visible' : ''));
            this.$el.attr('role', type === 'error' || type === 'warning' ? 'alert' : 'status');
            this.$el.find('.app-toast-icon i').attr('class', ICON[type] || ICON.info);
            this.$el.find('.app-toast-title').text(title || '');

            const $message = this.$el.find('.app-toast-message');
            $message.text(message || '').toggle(!!message).removeClass('is-expanded');
            // 세 줄을 넘는 글만 펼치기 커서를 보여준다
            requestAnimationFrame(() => {
                const el = $message[0];
                $message.toggleClass('is-clamped', !!el && el.scrollHeight > el.clientHeight + 1);
            });

            this.schedule(DURATION[type] || 0);
            return this;
        }

        schedule(ms) {
            clearTimeout(this.timer);
            this.remaining = ms;

            const $bar = this.$el.find('.app-toast-progress');
            $bar.css({transition: 'none', transform: 'scaleX(1)'}).toggle(ms > 0);

            if (ms > 0) {
                this.run();
            }
        }

        run() {
            const $bar = this.$el.find('.app-toast-progress');
            this.startedAt = Date.now();
            this.timer = setTimeout(() => this.close(), this.remaining);

            const total = DURATION[this.type] || this.remaining;
            const from = this.remaining / total;
            $bar.css({transition: 'none', transform: `scaleX(${from})`});
            $bar[0] && $bar[0].offsetWidth; // 리플로우: 위 값부터 줄어들게
            $bar.css({transition: `transform ${this.remaining}ms linear`, transform: 'scaleX(0)'});
        }

        pause() {
            if (!this.timer || this.remaining <= 0) return;

            clearTimeout(this.timer);
            this.timer = null;
            this.remaining = Math.max(0, this.remaining - (Date.now() - this.startedAt));

            const $bar = this.$el.find('.app-toast-progress');
            const total = DURATION[this.type] || 1;
            $bar.css({transition: 'none', transform: `scaleX(${this.remaining / total})`});
        }

        resume() {
            if (this.timer || this.remaining <= 0 || this.$el.hasClass('is-leaving')) return;
            this.run();
        }

        close() {
            clearTimeout(this.timer);
            this.timer = null;
            if (this.$el.hasClass('is-leaving')) return;

            this.$el.addClass('is-leaving').removeClass('is-visible');
            setTimeout(() => this.$el.remove(), 220);
        }

        success(title, message) { return this.set('success', title, message); }
        info(title, message) { return this.set('info', title, message); }
        warning(title, message) { return this.set('warning', title, message); }
        error(title, message) { return this.set('error', title, message); }
        fromError(xhr, title) { return this.set('error', title || '요청을 처리하지 못했습니다', Toast.errorMessage(xhr)); }
    }

    const Toast = {
        show(type, title, message) { return new ToastHandle(type, title, message); },
        success(title, message) { return this.show('success', title, message); },
        info(title, message) { return this.show('info', title, message); },
        warning(title, message) { return this.show('warning', title, message); },
        error(title, message) { return this.show('error', title, message); },
        loading(title, message) { return this.show('loading', title, message); },
        fromError(xhr, title) { return this.show('error', title || '요청을 처리하지 못했습니다', Toast.errorMessage(xhr)); },

        // ajax 실패(jqXHR)에서 사용자에게 보여줄 한 줄을 만든다
        errorMessage(xhr) {
            if (!xhr) return '';
            const json = xhr.responseJSON;
            if (json) {
                const msg = json.message || json.errorMsg || json.error;
                if (msg) return (json.code ? '[' + json.code + '] ' : '') + msg;
            }
            if (xhr.statusText === 'timeout') return '응답 시간이 초과되었습니다.';
            if (xhr.status === 0) return '서버에 연결할 수 없습니다.';
            return xhr.status ? `HTTP ${xhr.status}${xhr.statusText ? ' ' + xhr.statusText : ''}` : '';
        },

        busyButton(button) {
            const $btn = $(button);
            if (!$btn.length) return function() {};

            const $icon = $btn.find('i').first();
            const iconClass = $icon.attr('class');

            $btn.prop('disabled', true).addClass('is-busy').attr('aria-busy', 'true');
            $icon.attr('class', 'fas fa-circle-notch fa-spin');

            return function() {
                $btn.prop('disabled', false).removeClass('is-busy').removeAttr('aria-busy');
                if (iconClass !== undefined) $icon.attr('class', iconClass);
            };
        }
    };

    window.App = window.App || {};
    window.App.toast = Toast;
})(window, jQuery);
