/*
 * 워크플로우 빌더 [상세 설정 열기] 팝업 공통 로직 (SQL / Entity / 메시지처리 / Rest Client / 알림).
 * 코드 노드 화면(workflow-code.html)과 같은 사용감: 머리말의 저장 상태 배지(새로 만듦 / 저장 안 됨 / 저장됨),
 * 오른쪽 테스트 패널(JSON params → 서버에 저장된 정의로 실행 → 결과), Ctrl/⌘+S 저장, Ctrl/⌘+Enter 테스트.
 * 스타일은 /core/css/wf-function-popup.css (.wfp-app)
 *
 * const popup = new WfFunctionPopup({
 *     root: 'wfsql-app',                 // .wfp-app 요소 id
 *     storagePrefix: 'wf-sql-params:',   // 테스트 params 를 기능명별로 localStorage 에 기억
 *     defaultParams: () => '{}',         // 기억한 값이 없을 때의 params (문자열)
 *     emptyText: '...',                  // 결과가 없을 때의 안내
 *     testable: true,                    // false 면 테스트 패널 대신 안내만 둔다
 *     collect: () => ({...}),            // 저장 대상 값 (바뀌었는지 비교용)
 *     onSave: () => {},
 *     onTest: (params) => Promise<{ok, result, error}>
 * });
 */
class WfFunctionPopup {
    constructor(options) {
        this.options = Object.assign({testable: true, emptyText: '', defaultParams: () => '{}'}, options);
        this.$root = $('#' + this.options.root);
        this.name = null;
        this.snapshot = null;
        this.isNew = false;
        this.testSeq = 0;
        this.paramsEditor = null;

        const textarea = this.$root.find('textarea.wfp-params')[0];
        if (this.options.testable && textarea) {
            this.paramsEditor = CodeMirror.fromTextArea(textarea, {
                lineNumbers: false,
                lineWrapping: true,
                mode: {name: 'javascript', json: true},
                indentUnit: 4,
                tabSize: 4,
                extraKeys: this.editorKeys()
            });
            this.paramsEditor.on('change', (cm) => this.storeParams(cm.getValue()));
        }

        // 정의 쪽 입력이 바뀌면 저장 상태를 다시 본다 (테스트 패널은 저장 대상이 아니다)
        this.$root.on('input change', (e) => {
            if ($(e.target).closest('.wfp-side').length) return;
            this.updateState();
        });

        // 편집기 밖(입력칸 등)에서 누른 단축키. CodeMirror 안에서는 editorKeys() 가 받는다
        $(document).on('keydown', (e) => {
            if ($(e.target).closest('.CodeMirror').length) return;
            if (!(e.ctrlKey || e.metaKey)) return;
            if (e.key === 's' || e.key === 'S') {
                e.preventDefault();
                this.save();
            }
            else if (e.key === 'Enter') {
                e.preventDefault();
                this.test();
            }
        });

        this.renderResult(null);
    }

    // CodeMirror extraKeys 에 넣어 편집기 안에서도 단축키가 먹게 한다
    editorKeys(extra) {
        return Object.assign({
            'Ctrl-Enter': () => this.test(),
            'Cmd-Enter': () => this.test(),
            'Ctrl-S': () => this.save(),
            'Cmd-S': () => this.save()
        }, extra || {});
    }

    setName(name) {
        this.name = name;
        this.$root.find('.wfp-name').text(name || '').attr('title', name || '');
        if (this.paramsEditor) {
            this.paramsEditor.setValue(this.loadParams() || this.options.defaultParams());
            setTimeout(() => this.paramsEditor.refresh(), 20);
        }
    }

    /* ---------- 저장 상태 ---------- */

    // 불러오기(또는 저장 뒤 다시 불러오기)가 끝나면 부른다. justSaved 면 [저장됨] 배지를 띄운다
    loaded(isNew, justSaved) {
        this.isNew = !!isNew;
        this.snapshot = this.currentSnapshot();
        this.$root.toggleClass('is-saved', !!justSaved);
        this.$root.find('.wfp-delete').toggle(!this.isNew);
        this.updateState();
    }

    currentSnapshot() {
        try {
            return JSON.stringify(this.options.collect());
        }
        catch (e) {
            return null;
        }
    }

    isDirty() {
        return this.snapshot !== null && this.currentSnapshot() !== this.snapshot;
    }

    updateState() {
        if (this.snapshot === null) return;
        const dirty = this.isDirty();
        this.$root.toggleClass('is-new', this.isNew);
        this.$root.toggleClass('is-dirty', !this.isNew && dirty);
        if (dirty) this.$root.removeClass('is-saved');
    }

    save() {
        if (this.snapshot === null) return;
        this.options.onSave();
    }

    // 저장 버튼을 잠그고, 끝나면 풀 함수를 돌려준다
    busySave() {
        const $btn = this.$root.find('.wfp-save').prop('disabled', true);
        return () => $btn.prop('disabled', false);
    }

    message(text) {
        this.$root.find('.wfp-message').text(text || '');
    }

    errorMessage(error, fallback) {
        return (error && error.responseJSON && error.responseJSON.message) || fallback;
    }

    /* ---------- 테스트 params ---------- */

    paramsKey() {
        return this.options.storagePrefix + (typeof APPLICATION_ID !== 'undefined' ? APPLICATION_ID : '') + ':' + this.name;
    }

    loadParams() {
        if (!this.name) return null;
        try {
            return localStorage.getItem(this.paramsKey());
        }
        catch (e) {
            return null;
        }
    }

    storeParams(value) {
        if (!this.name) return;
        try {
            localStorage.setItem(this.paramsKey(), value);
        }
        catch (e) {
            // 저장소를 못 쓰면 다음에 다시 입력한다
        }
    }

    getParamsText() {
        return this.paramsEditor ? this.paramsEditor.getValue() : '';
    }

    setParamsText(text) {
        if (this.paramsEditor) this.paramsEditor.setValue(text);
    }

    /* ---------- 테스트 실행 ---------- */

    test() {
        if (!this.options.testable || !this.paramsEditor || !this.name) return;

        let params;
        try {
            const text = this.paramsEditor.getValue().trim();
            params = text ? JSON.parse(text) : null;
        }
        catch (e) {
            this.renderResult({ok: false, error: 'params 가 올바른 JSON 이 아닙니다.\n' + e.message});
            return;
        }

        // 테스트는 서버에 저장된 정의로 실행된다
        if (this.isNew) {
            this.renderResult({ok: false, error: '아직 저장되지 않았습니다. 먼저 저장한 뒤 테스트하세요.'});
            return;
        }
        if (this.isDirty()) {
            App.toast.warning('저장 안 됨', '저장하지 않은 변경은 테스트에 반영되지 않습니다. 저장된 정의로 실행합니다.');
        }

        const seq = ++this.testSeq;
        const startedAt = performance.now();
        const $btn = this.$root.find('.wfp-test').prop('disabled', true);
        this.renderResult({pending: true});

        Promise.resolve()
            .then(() => this.options.onTest(params))
            .then((outcome) => {
                $btn.prop('disabled', false);
                if (seq !== this.testSeq) return;
                this.renderResult(Object.assign({elapsed: Math.round(performance.now() - startedAt)}, outcome));
            })
            .catch((e) => {
                $btn.prop('disabled', false);
                if (seq !== this.testSeq) return;
                this.renderResult({ok: false, error: (e && e.message) || '실행 요청에 실패했습니다.'});
            });
    }

    // httpClient 호출을 테스트 결과 모양({ok, result, error})의 Promise 로 바꾼다.
    // 응답 본문의 resultCode 가 FAILURE 면 실패로 본다
    static request(method, url, query, body) {
        return new Promise((resolve) => {
            const success = (response) => {
                const failed = response && response.resultCode && response.resultCode !== 'SUCCESS';
                resolve({ok: !failed, result: response});
            };
            const failure = (error) => {
                const json = error && error.responseJSON;
                resolve({
                    ok: false,
                    error: (json && json.message) || `실행 요청에 실패했습니다. (HTTP ${error ? error.status : '?'})`,
                    result: json
                });
            };
            if (method === 'GET') httpClient.get(url, query || {}, success, failure);
            else httpClient.post(url, query || {}, body === undefined ? null : body, success, failure);
        });
    }

    renderResult(state) {
        const $box = this.$root.find('.wfp-result');
        if (!$box.length) return;

        if (!state) {
            $box.html(`<div class="wfp-empty"><i class="fas fa-flask"></i><b>테스트 결과</b><span>${this.options.emptyText}</span></div>`);
            return;
        }
        if (state.pending) {
            $box.html(`<div class="wfp-result-status is-pending"><i class="fas fa-circle-notch wfp-spin"></i> 실행 중</div>`);
            return;
        }

        const time = state.elapsed != null ? `<span class="wfp-result-time">${state.elapsed}ms</span>` : '';
        const hasResult = state.result !== undefined && state.result !== null;
        const copy = hasResult ? `<button type="button" class="wfp-result-copy" title="결과 복사"><i class="far fa-copy"></i></button>` : '';
        const status = state.ok
            ? `<div class="wfp-result-status is-success"><i class="fas fa-check-circle"></i> 성공 · 결과${time}${copy}</div>`
            : `<div class="wfp-result-status is-error"><i class="fas fa-times-circle"></i> 실행 실패${time}${copy}</div>`;

        $box.html(status);
        if (state.error) {
            $box.append($('<div class="wfp-result-error"></div>').text(state.error));
        }
        if (hasResult) {
            const json = JSON.stringify(state.result, null, 2);
            $box.append(`<pre class="wfp-code">${WfFunctionPopup.highlightJson(json)}</pre>`);
            $box.find('.wfp-result-copy').on('click', () => WfFunctionPopup.copy(json));
        }
    }

    /* ---------- 목록을 따로 불러오는 select (데이터소스 등) ----------
       목록과 저장된 값 중 어느 쪽이 먼저 와도 값이 사라지지 않도록, 넣으려던 값을 기억해 둔다 */

    static fillSelect(id, codes) {
        const $select = $('#' + id);
        App.util.setCodeBox(id, codes, {useFirstItem: true, firstItemLabel: '선택', firstItemValue: ''});
        const wanted = $select.data('wfp-value');
        if (wanted != null) {
            // 목록에 없는 값(지워진 데이터소스)도 보이도록 남긴다
            if (wanted !== '' && !$select.find('option').filter((i, o) => o.value === wanted).length) {
                $select.append($('<option></option>').attr('value', wanted).text(wanted + ' (없음)'));
            }
            $select.val(wanted);
        }
        $select.data('wfp-loaded', true);
    }

    static setSelect(id, value) {
        const $select = $('#' + id);
        const wanted = value == null ? '' : String(value);
        $select.data('wfp-value', wanted);
        if ($select.data('wfp-loaded') && wanted !== '' && !$select.find('option').filter((i, o) => o.value === wanted).length) {
            $select.append($('<option></option>').attr('value', wanted).text(wanted + ' (없음)'));
        }
        $select.val(wanted);
    }

    static selectValue(id) {
        const $select = $('#' + id);
        const value = $select.val();
        return value == null ? ($select.data('wfp-value') || '') : value;
    }

    static copy(text) {
        if (navigator.clipboard && navigator.clipboard.writeText) {
            navigator.clipboard.writeText(text).then(
                () => App.toast.success('복사했습니다.'),
                () => App.toast.error('복사하지 못했습니다.')
            );
        }
    }

    static escape(text) {
        return String(text == null ? '' : text)
            .replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;')
            .replace(/"/g, '&quot;').replace(/'/g, '&#39;');
    }

    // 키/문자열/숫자/불리언/null 에 색을 입힌다. 토큰을 먼저 나누고 조각마다 이스케이프한다
    static highlightJson(json) {
        const text = json == null ? '' : String(json);
        const tokenPattern = /("(?:\\.|[^"\\])*")(\s*:)?|\b(?:true|false)\b|\bnull\b|-?\d+(?:\.\d+)?(?:[eE][+-]?\d+)?/g;
        let html = '';
        let lastIndex = 0;
        let matched;
        while ((matched = tokenPattern.exec(text)) !== null) {
            html += WfFunctionPopup.escape(text.slice(lastIndex, matched.index));
            const token = matched[0];
            if (matched[1]) {
                html += `<span class="${matched[2] ? 'json-key' : 'json-string'}">${WfFunctionPopup.escape(matched[1])}</span>${matched[2] || ''}`;
            }
            else {
                const css = token === 'true' || token === 'false' ? 'json-boolean' : (token === 'null' ? 'json-null' : 'json-number');
                html += `<span class="${css}">${WfFunctionPopup.escape(token)}</span>`;
            }
            lastIndex = tokenPattern.lastIndex;
        }
        return html + WfFunctionPopup.escape(text.slice(lastIndex));
    }
}

/*
 * 인라인 편집 표. columns: [{field, label, type:'text'|'number'|'select'|'check', options, editable, width, placeholder}]
 * 행을 더하거나 지우면 onChange 를 부른다 (칸 입력은 input/change 이벤트가 그대로 올라간다)
 */
class WfEditableTable {
    constructor(containerId, columns, options) {
        this.containerId = containerId;
        this.columns = columns;
        this.options = Object.assign({emptyText: '항목이 없습니다.', onChange: null}, options);
        this.data = [];
        this.render();
    }

    setData(data) {
        this.data = (data || []).map(d => Object.assign({}, d));
        this.render();
    }

    getData() {
        return this.data;
    }

    addRow(defaults) {
        this.data.push(Object.assign({}, defaults));
        this.render();
        this.changed();
        const $inputs = $('#' + this.containerId).find('tbody tr:last-child .wfp-cell-input');
        $inputs.first().trigger('focus');
    }

    removeRow(index) {
        this.data.splice(index, 1);
        this.render();
        this.changed();
    }

    changed() {
        if (this.options.onChange) this.options.onChange();
    }

    render() {
        const $container = $('#' + this.containerId);
        $container.empty();

        const $table = $('<table class="wfp-table"></table>');
        const $theadRow = $('<tr></tr>');
        for (const col of this.columns) {
            const $th = $('<th></th>').text(col.label);
            if (col.width) $th.css('width', col.width);
            $theadRow.append($th);
        }
        $theadRow.append('<th class="wfp-table-action-col"></th>');
        $table.append($('<thead></thead>').append($theadRow));

        const $tbody = $('<tbody></tbody>');
        if (this.data.length === 0) {
            $tbody.append($(`<tr><td colspan="${this.columns.length + 1}" class="wfp-table-empty"></td></tr>`)
                .find('td').text(this.options.emptyText).end());
        }

        this.data.forEach((row, idx) => {
            const $tr = $('<tr></tr>');
            for (const col of this.columns) {
                const $td = $('<td></td>');
                if (col.editable === false) {
                    $td.append($('<span class="wfp-cell-text"></span>').text(row[col.field] != null ? row[col.field] : ''));
                }
                else if (col.type === 'select') {
                    const $select = $('<select class="wfp-cell-input"></select>');
                    for (const opt of col.options) {
                        $select.append($('<option></option>').attr('value', opt.code).text(opt.name));
                    }
                    $select.val(row[col.field]);
                    $select.on('change', (e) => { row[col.field] = $(e.target).val(); });
                    $td.append($select);
                }
                else if (col.type === 'check') {
                    const $chk = $('<input type="checkbox">');
                    $chk.prop('checked', !!row[col.field]);
                    $chk.on('change', (e) => { row[col.field] = e.target.checked; });
                    $td.append($chk);
                }
                else {
                    const $input = $(`<input type="${col.type === 'number' ? 'number' : 'text'}" class="wfp-cell-input" autocomplete="off"${col.type === 'number' ? ' step="1"' : ''}>`);
                    if (col.placeholder) $input.attr('placeholder', col.placeholder);
                    $input.val(row[col.field] != null ? row[col.field] : '');
                    $input.on('input', (e) => {
                        const value = $(e.target).val();
                        // 숫자 칸은 숫자로 보낸다 (서버가 Integer 로 받는다). 비우면 null
                        if (col.type === 'number') {
                            const number = parseInt(value, 10);
                            row[col.field] = isNaN(number) ? null : number;
                        }
                        else {
                            row[col.field] = value;
                        }
                    });
                    $td.append($input);
                }
                $tr.append($td);
            }

            const $actionTd = $('<td class="wfp-table-action-col"></td>');
            const $delBtn = $('<button type="button" class="wfp-icon-btn is-danger" title="행 삭제"><i class="fas fa-times"></i></button>');
            $delBtn.on('click', () => this.removeRow(idx));
            $actionTd.append($delBtn);
            $tr.append($actionTd);

            $tbody.append($tr);
        });

        $table.append($tbody);
        $container.append($table);
    }
}
