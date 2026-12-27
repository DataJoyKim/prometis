/**
 * 화면빌더 내에서 사용할수있는 utils 함수.
 */
class ViewBuilderUtil {
    constructor() {
        this.grid = App.grid;
        this.modalPopup = App.modalPopup;
        this.popup = App.popup;
        this.httpClient = App.httpClient;
        this.workflowClient = App.workflowClient;
        this.toolbar = {
            refresh: function () {
                window.location.reload();
            },
            share: function () {
                const url = location.origin + "/" + APPLICATION_ID + "/pages/" + App.objectCode;

                navigator.clipboard.writeText(url)
                    .then(() => {
                        alert("URL이 복사되었습니다.");
                    });
            }
        }
    }

    /**
     * 데이터의 첫 행과 $el 안의 입력칸(data-link)을 JsViews 로 양방향 연결하고, 연결한 데이터를 돌려준다.
     * 받은 데이터는 수정(U)이고, 데이터가 없으면 신규(C) 행을 만들어 연결한다.
     */
    link($el, data) {
        let rows = Array.isArray(data) ? data : (data ? [data] : []);
        if(!rows[0]) {
            rows = [this.newRow($el)];
        }
        else if(this.hasField($el)) {
            // 같은 응답을 그리는 시트에 수정 표시가 붙지 않게 복사본에 넣는다
            rows = rows.map(row => ({...row, _status: row._status || 'U'}));
        }

        // 이전 연결을 먼저 끊지 않으면 입력한 값이 이전 데이터에도 들어간다
        $.unlink($el);
        $.link(true, $el, rows[0]);

        return rows;
    }

    // 필드명이 있는 입력칸이 있는지
    hasField($el) {
        return $el.find('[data-link]').length > 0;
    }

    // 입력칸들의 처음 값을 담은 신규(C) 행
    newRow($el) {
        const row = this.hasField($el) ? {_status: 'C'} : {};
        $el.find('[data-link]').each(function() {
            const fieldLink = $(this).data('fieldLink');
            const value = fieldLink?.defaultValue?.();
            if(value !== undefined && value !== null && value !== '') {
                row[fieldLink.field] = value;
            }
        });

        return row;
    }
}

// 입력칸과 데이터 사이의 값 변환 (ViewObject.linkField 가 data-link 에 적는다)
$.views.converters({
    vbToView: function(value) {
        const toView = $(this.linkCtx.elem).data('fieldLink').toView;
        return toView ? toView(value) : (value ?? '');
    },
    vbToData: function(value) {
        const toData = $(this.linkCtx.elem).data('fieldLink').toData;
        const data = (value === '') ? null : value;
        return toData ? toData(data) : data;
    }
});
