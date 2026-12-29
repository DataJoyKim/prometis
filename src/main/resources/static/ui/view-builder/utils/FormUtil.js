/**
 * 폼(Form.js)의 데이터 연결과 입력값 검증. 화면 스크립트에서는 VB.utils.form 으로 쓴다.
 * 입력칸마다의 연결 정보는 ViewObject.linkField 가 넣는 fieldLink 다.
 */
class FormUtil {
    constructor() {
        // 값을 고치면 그 칸의 오류 표시를 지운다. 시작일을 고치면 그 날짜와 비교한 종료일의 표시도 지운다
        // (change 는 값을 고치지 않아도 포커스가 옮겨질 때 일어날 수 있어 쓰지 않는다)
        $(document).on('input', '.ui-field', (e) => {
            const $field = $(e.currentTarget);
            this.clearErrors($field);

            const field = $(e.target).data('fieldLink')?.field;
            if(field) {
                $field.closest('.form').find('[data-link]')
                    .filter((i, el) => $(el).data('fieldLink')?.minField === field)
                    .each((i, el) => this.clearErrors($(el).closest('.ui-field')));
            }
        });
    }

/* =======================================
 * 데이터 연결
 * ======================================= */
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

        this.clearErrors($el);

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

/* =======================================
 * 입력값 검증
 * ======================================= */
    /**
     * 메시지 ID(dataProvider)의 폼 입력칸을 검사한다. 틀린 칸을 모두 표시하고 첫 번째 칸으로 이동한 뒤 false 를 돌려준다.
     * 숨긴 칸과 삭제할 행(_status D)은 검사하지 않는다. 메시지 ID 는 배열로 여러 개 줄 수 있다.
     */
    validate(messageIds) {
        const ids = [].concat(messageIds);
        const findForms = (id) => $('div.form').filter((i, el) => $(el).attr('dataProvider') === id);
        const failed = [];

        ids.forEach(id => this.clearErrors(findForms(id)));

        for(const id of ids) {
            const row = VB.globalVariable.getMessage()[id]?.[0] || {};
            if(row._status === 'D') {
                continue;
            }

            findForms(id).each((i, form) => {
                $(form).find('[data-link]').each((j, el) => {
                    const $field = $(el).closest('.ui-field');
                    // 폼 안의 다른 폼에 속한 칸은 그 폼을 보낼 때 검사한다
                    if($(el).closest('.form')[0] !== form || $field.css('display') === 'none') {
                        return;
                    }

                    const message = this.fieldError($(el).data('fieldLink'), row);
                    if(message) {
                        this.showError($field, message);
                        failed.push(el);
                    }
                });
            });
        }

        if(failed[0]) {
            this.moveToField($(failed[0]));
        }

        return failed.length === 0;
    }

    fieldError(fieldLink, row) {
        if(!fieldLink) {
            return null;
        }

        const value = row[fieldLink.field];
        const isBlank = (value === null || value === undefined || String(value).trim() === '');
        if(fieldLink.isEmpty ? fieldLink.isEmpty(value) : isBlank) {
            return fieldLink.required ? (fieldLink.requiredMessage || '필수 입력입니다.') : null;
        }

        return fieldLink.validate?.(value, row) || null;
    }

    // 입력칸 아래에 오류를 보여준다. target 은 컴포넌트 ID 또는 .ui-field 요소다
    showError(target, message) {
        const $field = (typeof target === 'string') ? $(document.getElementById(target)).closest('.ui-field') : target;
        this.clearErrors($field);

        const $error = $('<div class="ui-field-error" role="alert"></div>').text(message);
        const $label = $field.children('label');
        if($field.hasClass('d-flex') && $label.length) {
            // 라벨 옆 입력칸의 왼쪽 선에 맞춘다
            $error.css('padding-left', $label.outerWidth(true));
        }

        $field.addClass('ui-invalid').append($error);
        $field.find('input, select, textarea').attr('aria-invalid', 'true');
    }

    // $el 과 그 안의 오류 표시를 지운다
    clearErrors($el) {
        const $fields = $el.find('.ui-field.ui-invalid').addBack('.ui-field.ui-invalid');
        $fields.removeClass('ui-invalid').children('.ui-field-error').remove();
        $fields.find('[aria-invalid]').removeAttr('aria-invalid');
    }

    moveToField($input) {
        // 날짜 칸은 포커스를 주면 달력이 열려 오류를 가리므로 화면에 보이게만 한다
        if(!$input.data('daterangepicker')) {
            $input[0].focus({preventScroll: true});
        }
        $input.closest('.ui-field')[0].scrollIntoView({block: 'nearest'});
    }

    // 폼에서 필드명이 field 인 입력칸의 라벨
    fieldLabel($form, field) {
        return $form.find('[data-link]')
            .filter((i, el) => $(el).data('fieldLink')?.field === field)
            .first().closest('.ui-field').children('label').text();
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
