/**
 * 화면빌더 좌측 패널의 AI Chat (view-builder.html).
 *
 * 질문을 보내면 서버가 뒤에서 처리하고, 이 화면은 대화를 주기적으로 읽어 진행 상황을 보여준다.
 * AI 가 만든 화면/워크플로우는 초안이며 [적용] 을 눌러야 저장된다. SQL 스크립트는 보여주기만 한다.
 * 모델이 만든 글은 모두 이스케이프한 뒤 markdown() 이 아는 모양만 태그로 바꾼다.
 */
(function($) {
    const API = `/${APPLICATION_ID}/console/api/ai`;
    const POLL_MS = 1200;
    const EXAMPLES = [
        '목록을 조회하고 조건으로 검색하는 화면을 만들어줘',
        '등록, 수정, 삭제가 되는 입력 화면을 만들어줘. 테이블도 새로 필요해',
        '이 화면에 엑셀 다운로드 버튼을 추가해줘'
    ];
    const ACTION_LABELS = {CREATE: '추가', UPDATE: '수정', DELETE: '삭제'};
    const KIND_LABELS = {
        ViewObject: '화면', ViewAction: '화면 액션', Menu: '메뉴', CommonCodeKind: '공통코드', Workflow: '워크플로우', Query: '쿼리',
        Entity: '엔티티', RestClient: '외부 API 호출', Notification: '알림', MessageProcessor: '메시지 가공', CodeFunction: '코드'
    };

    let SETTING = null;
    let OPENED = false;
    // 지금 대화를 보여주는 화면. 화면을 바꾸면 늦게 온 응답은 버린다
    let OBJECT = null;
    let MESSAGES = [];
    let DRAFT = null;
    let DOCUMENTS = [];
    // 올리고 있는 파일 이름
    let UPLOADING = null;
    let RUNNING = false;
    let BUSY = false;
    let TIMER = null;
    // 이 대화가 임시 대화인지. 지워질 시각이 되면 화면에서도 치운다
    let TEMPORARY = false;
    let EXPIRE_TIMER = null;
    // 마지막으로 불러오거나 저장한 캔버스. 저장하지 않은 변경이 있는지 본다
    let BASELINE = null;

    const request = (method, path, data) => $.ajax({
        url: API + path, method: method,
        contentType: 'application/json', data: data === undefined ? undefined : JSON.stringify(data)
    });
    const query = (extra) => '?' + $.param($.extend({objectCode: OBJECT}, extra));
    const escape = (text) => $('<div>').text(text == null ? '' : text).html().replace(/"/g, '&quot;');

    /* ================= 탭 ================= */

    function selectTab(tab) {
        const ai = tab === 'AI';
        $('#left-panel').toggleClass('vb-ai-open', ai);
        $('.vb-left-tab').each(function() {
            const active = $(this).data('tab') === tab;
            $(this).toggleClass('active', active).attr('aria-selected', active);
        });
        OPENED = ai;
        notifyCanvasResized();
        if(ai) {
            if(!SETTING) {
                loadSetting();
            }
            openConversation();
            $('#aiInput').trigger('focus');
        }
        else {
            clearTimeout(TIMER);
        }
    }

    /* ================= 대화 ================= */

    function openConversation() {
        const code = CURRENT_OBJECT && CURRENT_OBJECT.type !== 'FILE' ? CURRENT_OBJECT.objectCode : null;
        clearTimeout(TIMER);
        clearTimeout(EXPIRE_TIMER);
        if(OBJECT !== code) {
            OBJECT = code;
            MESSAGES = [];
            DOCUMENTS = [];
            DRAFT = null;
            RUNNING = false;
            render();
        }
        if(code) {
            load(0);
        }
    }

    function load(from) {
        const code = OBJECT;
        clearTimeout(TIMER);
        request('GET', '/chat' + query({from: from})).done(function(state) {
            if(code !== OBJECT) {
                return;
            }
            const loaded = state.messages || [];
            MESSAGES = MESSAGES.filter(message => message.id < from).concat(loaded);
            RUNNING = state.running;
            DRAFT = state.draft || null;
            DOCUMENTS = state.documents || [];
            TEMPORARY = state.temporary;
            clearTimeout(EXPIRE_TIMER);
            if(state.expiresInMs !== null) {
                EXPIRE_TIMER = setTimeout(() => load(0), state.expiresInMs + 1000);
            }
            render();
            if(RUNNING && OPENED) {
                const last = loaded.find(message => message.status === 'RUNNING');
                TIMER = setTimeout(() => load(last ? last.id : from), POLL_MS);
            }
        }).fail(function(xhr) {
            if(code !== OBJECT || !OPENED) {
                return;
            }
            if(RUNNING) {
                // 잠깐 끊긴 것일 수 있다
                TIMER = setTimeout(() => load(from), POLL_MS * 4);
                return;
            }
            App.toast.fromError(xhr, '대화를 불러오지 못했습니다');
        });
    }

    function canvasText() {
        try {
            return JSON.stringify(VB.builder.getViewData());
        }
        catch(e) {
            return null;
        }
    }

    function isCanvasDirty() {
        return CONTENT_READY && ((BUILDER_TAB === 'JSON' && JSON_DIRTY) || (BASELINE !== null && canvasText() !== BASELINE));
    }

    async function send(text) {
        const message = (text || $('#aiInput').val()).trim();
        if(!message || RUNNING || BUSY || UPLOADING || !OBJECT) {
            return;
        }
        if(!SETTING || !SETTING.configured) {
            openSetting();
            return;
        }
        if(isCanvasDirty()) {
            // AI 는 저장된 화면을 읽는다
            if(!(await App.confirm({title: '저장하지 않은 변경이 있습니다', message: 'AI 는 저장된 화면을 기준으로 작업합니다. 지금 화면을 저장하고 보낼까요?', confirmText: '저장하고 보내기'}))) {
                return;
            }
            save(() => post(message));
            return;
        }
        post(message);
    }

    function post(message) {
        const code = OBJECT;
        BUSY = true;
        renderComposer();
        request('POST', '/chat', {objectCode: code, message: message}).done(function() {
            $('#aiInput').val('');
            if(code === OBJECT) {
                RUNNING = true;
                load(0);
            }
        }).fail(function(xhr) {
            App.toast.fromError(xhr, '보내지 못했습니다');
            if(code === OBJECT) {
                load(0);
            }
        }).always(function() {
            BUSY = false;
            renderComposer();
        });
    }

    function cancel() {
        $('#aiSend').prop('disabled', true);
        request('POST', '/chat/cancel', {objectCode: OBJECT}).fail(xhr => App.toast.fromError(xhr, '중지하지 못했습니다')).always(() => load(0));
    }

    async function clear() {
        if(!OBJECT || (MESSAGES.length === 0 && DOCUMENTS.length === 0)) {
            return;
        }
        if(RUNNING) {
            App.toast.warning('AI 가 답하고 있습니다', '중지한 뒤에 새 대화를 시작해주세요.');
            return;
        }
        const message = DRAFT ? '지금까지의 대화와 첨부 문서, 적용하지 않은 초안이 사라집니다.' : '지금까지의 대화와 첨부 문서가 사라집니다.';
        if(!(await App.confirm({title: '새 대화를 시작할까요?', message: message, confirmText: '새 대화', danger: true}))) {
            return;
        }
        request('DELETE', '/chat' + query()).done(() => load(0)).fail(xhr => App.toast.fromError(xhr, '대화를 지우지 못했습니다'));
    }

    /* ================= 첨부 문서 ================= */

    // 문서는 대화에 붙어 있고, 질문할 때마다 AI 가 필요한 부분을 읽는다
    async function attach(files) {
        const code = OBJECT;
        if(!code || !files.length) {
            return;
        }
        if(!SETTING || !SETTING.configured) {
            openSetting();
            return;
        }
        if(RUNNING || BUSY || UPLOADING) {
            App.toast.warning('지금은 첨부할 수 없습니다', 'AI 의 답이나 올리던 문서가 끝난 뒤에 다시 해주세요.');
            return;
        }
        for(const file of files) {
            if(code !== OBJECT) {
                break;
            }
            if(DOCUMENTS.length >= SETTING.maxDocuments) {
                App.toast.warning('더 첨부할 수 없습니다', `문서는 대화 하나에 ${SETTING.maxDocuments}개까지입니다.`);
                break;
            }
            if(file.size > SETTING.maxDocumentMegabytes * 1024 * 1024) {
                App.toast.warning(file.name, `문서는 ${SETTING.maxDocumentMegabytes}MB 까지 올릴 수 있습니다.`);
                continue;
            }
            UPLOADING = file.name;
            renderComposer();
            const form = new FormData();
            form.append('objectCode', code);
            form.append('file', file);
            try {
                const added = await $.ajax({url: API + '/chat/documents', method: 'POST', data: form, processData: false, contentType: false});
                if(code === OBJECT) {
                    DOCUMENTS = DOCUMENTS.concat(added);
                }
                if(added.notice) {
                    App.toast.warning(file.name, added.notice);
                }
            }
            catch(xhr) {
                App.toast.fromError(xhr, `${file.name} 을(를) 첨부하지 못했습니다`);
            }
            UPLOADING = null;
            renderComposer();
        }
        if(code === OBJECT) {
            load(0);
        }
    }

    function removeDocument(button) {
        const code = OBJECT;
        $(button).prop('disabled', true);
        request('DELETE', '/chat/documents/' + $(button).data('id') + query()).fail(xhr => App.toast.fromError(xhr, '문서를 빼지 못했습니다')).always(function() {
            if(code === OBJECT) {
                load(0);
            }
        });
    }

    function renderDocuments() {
        const provider = SETTING && SETTING.configured ? SETTING.providers.find(row => row.code === SETTING.provider).label : 'AI 업체';
        const chips = DOCUMENTS.map(row => `<span class="ai-doc${row.notice ? ' has-notice' : ''}" title="${escape(row.fileName + ' · ' + row.textLength.toLocaleString() + '자' + (row.notice ? '\n' + row.notice : ''))}">
            <i class="far ${row.notice ? 'fa-question-circle' : 'fa-file-alt'}"></i><span>${escape(row.fileName)}</span>
            <button type="button" data-act="removeDocument" data-id="${row.id}" ${RUNNING ? 'disabled' : ''} title="문서 빼기" aria-label="${escape(row.fileName)} 빼기"><i class="fas fa-times"></i></button></span>`);
        if(UPLOADING) {
            chips.push(`<span class="ai-doc"><i class="fas fa-circle-notch fa-spin"></i><span>${escape(UPLOADING)} 읽는 중</span></span>`);
        }
        $('#aiDocuments').html(chips.length ? chips.join('') + `<div class="ai-doc-note">질문을 보내면 문서 내용이 ${escape(provider)}(으)로 전송됩니다. 원본 파일은 저장하지 않습니다.</div>` : '');
        $('#aiAttach').prop('disabled', !OBJECT || RUNNING || BUSY || !!UPLOADING);
        if(SETTING) {
            const types = SETTING.documentExtensions.map(extension => '.' + extension).join(',');
            $('#aiFile').attr('accept', types);
            $('#aiAttach').attr('title', `기획서 첨부 (${SETTING.documentExtensions.join(', ')} · ${SETTING.maxDocumentMegabytes}MB 까지)`);
        }
    }

    /* ================= 보관 방식 ================= */

    const keepText = () => `${SETTING.retentionDays}일간 보관`;
    const temporaryText = () => (SETTING.temporaryMinutes % 60 ? `${SETTING.temporaryMinutes}분` : `${SETTING.temporaryMinutes / 60}시간`) + ' 뒤 자동 삭제';

    function renderRetention() {
        if(!SETTING) {
            return;
        }
        $('#aiRetentionLabel').text(TEMPORARY ? '임시 대화' : '대화 보관');
        $('#aiRetentionNote').text(TEMPORARY ? '마지막 사용 ' + temporaryText() : keepText());
        $('#aiKeepText').text(SETTING.temporaryOnly ? '관리자가 임시 대화만 허용했습니다' : keepText() + '. 여러 날에 걸쳐 이어서 작업할 때');
        $('#aiTemporaryText').text('마지막 사용 ' + temporaryText() + '. 첨부 문서와 적용하지 않은 초안도 지웁니다');
        $('#aiRetentionMenu .ai-retention-item').each(function() {
            const temporary = $(this).data('temporary');
            $(this).toggleClass('active', temporary === TEMPORARY).prop('disabled', !temporary && SETTING.temporaryOnly);
        });
    }

    async function changeRetention(temporary) {
        const code = OBJECT;
        if(!code || temporary === TEMPORARY) {
            return;
        }
        if(temporary && (MESSAGES.length || DOCUMENTS.length) && !(await App.confirm({title: '임시 대화로 바꿀까요?', confirmText: '바꾸기',
            message: `지금까지의 대화와 첨부 문서, 적용하지 않은 초안이 마지막 사용 ${temporaryText()}됩니다. 이미 적용한 화면과 워크플로우는 그대로입니다.`}))) {
            return;
        }
        request('PUT', '/chat/retention', {objectCode: code, temporary: temporary})
            .done(() => App.toast.success(temporary ? '임시 대화로 바꿨습니다' : '대화를 보관합니다', '새로 시작하는 대화에도 적용됩니다.'))
            .fail(xhr => App.toast.fromError(xhr, '바꾸지 못했습니다'))
            .always(function() {
                if(code === OBJECT) {
                    load(0);
                }
            });
    }

    /* ================= 초안 ================= */

    const draftTouchesCanvas = () => DRAFT.changes.some(change => change.kind === 'ViewObject' && change.id === OBJECT);

    async function apply() {
        const draft = DRAFT;
        const hasScript = lastScripts().length > 0;
        const lines = ['화면과 워크플로우 ' + draft.changes.length + '건이 저장되어 바로 쓰입니다.'];
        if(hasScript) {
            lines.push('SQL 스크립트는 자동으로 실행되지 않습니다. DB 에서 먼저 실행했는지 확인해주세요.');
        }
        if(draft.conflicts.length) {
            lines.push('초안을 만든 뒤 저장된 내용이 바뀐 파일이 있습니다. 적용하면 그 변경은 사라집니다: ' + draft.conflicts.join(', '));
        }
        if(draftTouchesCanvas() && isCanvasDirty()) {
            lines.push('저장하지 않은 캔버스의 변경은 사라집니다.');
        }
        if(!(await App.confirm({title: '초안을 적용할까요?', message: lines.join('\n'), confirmText: '적용', danger: draft.conflicts.length > 0}))) {
            return;
        }

        const code = OBJECT;
        const toast = App.toast.loading('초안을 적용하고 있습니다');
        setDraftBusy(true);
        request('POST', '/draft/apply', {objectCode: code, version: draft.version, force: draft.conflicts.length > 0}).done(function(result) {
            toast.success('적용했습니다', `추가 ${result.created}건, 수정 ${result.updated}건`);
            (result.warnings || []).forEach(warning => App.toast.warning('확인이 필요합니다', warning));
            if(code === OBJECT) {
                if(draft.changes.some(change => change.kind === 'ViewObject' && change.id === code)) {
                    window.load();
                }
                refreshMenuLinks();
            }
        }).fail(xhr => toast.fromError(xhr, '적용하지 못했습니다')).always(function() {
            if(code === OBJECT) {
                load(0);
            }
        });
    }

    async function discard() {
        if(!(await App.confirm({title: '초안을 버릴까요?', message: 'AI 가 만든 변경이 사라집니다. 저장된 화면은 그대로입니다.', confirmText: '버리기', danger: true}))) {
            return;
        }
        setDraftBusy(true);
        request('DELETE', '/draft' + query()).fail(xhr => App.toast.fromError(xhr, '초안을 버리지 못했습니다')).always(() => load(0));
    }

    // 상단의 Preview 버튼과 같은 레이어 팝업에 초안을 보여준다
    function preview(button) {
        const code = OBJECT;
        const done = App.toast.busyButton(button);
        request('POST', '/draft/preview', {objectCode: code}).done(function(result) {
            // 기다리는 사이 다른 화면으로 바꿨으면 열지 않는다
            if(code !== OBJECT) {
                return;
            }
            App.modalPopup.open(result.url, {
                title: `초안 미리보기 - ${$('#objectName').val() || code}`,
                size: 'modal-fullscreen',
                height: '88vh'
            });
        }).fail(xhr => App.toast.fromError(xhr, '미리보기를 만들지 못했습니다')).always(done);
    }

    function openDiff() {
        const files = DRAFT.changes.flatMap(change => change.files);
        const $files = $('#aiDiffFiles').empty();
        files.forEach(function(file) {
            $('<button type="button"></button>').text(file.path).on('click', function() {
                $files.children().removeClass('active');
                $(this).addClass('active');
                App.diffView.render('#aiDiffView', file.before, file.after);
                $('#aiDiffView').scrollTop(0);
            }).appendTo($files);
        });
        $('#aiDiffModal').modal('show');
        $files.children().first().trigger('click');
    }

    const setDraftBusy = (busy) => $('#aiDraft button').prop('disabled', busy);

    /* ================= 그리기 ================= */

    function lastScripts() {
        return MESSAGES.flatMap(message => message.scripts || []);
    }

    function render() {
        renderMessages();
        renderDraft();
        renderComposer();
    }

    function renderMessages() {
        const $box = $('#aiMessages');
        const atBottom = $box[0].scrollHeight - $box.scrollTop() - $box.innerHeight() < 60;
        const opened = $box.find('.ai-steps[open]').map((i, el) => $(el).data('id')).get();

        if(MESSAGES.length === 0) {
            $box.html(emptyHtml());
            return;
        }
        $box.html(MESSAGES.map(messageHtml).join(''));
        $box.find('.ai-steps').each(function() {
            if(opened.includes($(this).data('id'))) {
                this.open = true;
            }
        });
        if(atBottom || MESSAGES[MESSAGES.length - 1].id !== $box.data('last')) {
            $box.scrollTop($box[0].scrollHeight);
        }
        $box.data('last', MESSAGES[MESSAGES.length - 1].id);
    }

    function emptyHtml() {
        if(SETTING && !SETTING.configured) {
            return `<div class="ai-empty"><i class="fas fa-key"></i><p>${SETTING.editable
                ? 'AI 업체와 API 키를 등록하면 쓸 수 있습니다.</p><button type="button" class="ai-btn" data-act="setting">AI 설정</button>'
                : '아직 AI 설정이 없습니다.<br>애플리케이션 관리자에게 등록을 요청해주세요.</p>'}</div>`;
        }
        return `<div class="ai-empty"><i class="fas fa-magic"></i><p>만들거나 고치고 싶은 것을 적어주세요.<br>화면과 워크플로우의 초안을 만들어 드립니다.<br>기획서가 있으면 <i class="fas fa-paperclip"></i> 로 첨부하거나 여기에 끌어다 놓으세요.</p>
            ${EXAMPLES.map(text => `<button type="button" class="ai-example" data-act="example">${escape(text)}</button>`).join('')}</div>`;
    }

    // 기록에는 모델도 읽는 DSL 종류 이름이 들어 있다
    const eventText = (text) => text.replace(/\b[A-Z][A-Za-z]+(?= \S)/g, kind => KIND_LABELS[kind] || kind);

    function messageHtml(message) {
        if(message.role === 'USER') {
            return `<div class="ai-msg ai-msg-user">${escape(message.content)}</div>`;
        }
        if(message.role === 'EVENT') {
            return `<div class="ai-msg ai-msg-event"><i class="fas fa-check"></i>${escape(eventText(message.content))}</div>`;
        }

        const running = message.status === 'RUNNING';
        const steps = message.steps || [];
        let html = '';
        if(steps.length) {
            const items = steps.map(step => `<li class="${step.result === 'ERROR' ? 'is-error' : ''}"><i class="fas ${step.result === 'RUNNING' ? 'fa-circle-notch fa-spin' : step.result === 'ERROR' ? 'fa-redo' : 'fa-check'}"></i> ${escape(step.label)} <span>${escape(step.detail)}</span></li>`).join('');
            html += `<details class="ai-steps" data-id="${message.id}"><summary><i class="fas fa-chevron-right"></i>작업 ${steps.length}단계</summary><ul>${items}</ul></details>`;
        }
        html += `<div class="ai-text">${markdown(message.content || '')}</div>`;
        if(running) {
            const last = steps[steps.length - 1];
            const doing = last && last.result === 'RUNNING' ? last.label : (message.content ? '작성 중' : '생각하는 중');
            html += `<div class="ai-working"><i class="fas fa-circle-notch fa-spin"></i> ${escape(doing)}</div>`;
        }
        (message.scripts || []).forEach((script, index) => html += scriptHtml(script, message.id, index));
        if(message.status === 'FAILED' || message.status === 'CANCELED') {
            html += `<div class="ai-fail ${message.status === 'CANCELED' ? 'is-canceled' : ''}">${escape(message.errorMessage)}</div>`;
        }
        return `<div class="ai-msg">${html}</div>`;
    }

    function scriptHtml(script, messageId, index) {
        const data = `data-message="${messageId}" data-index="${index}"`;
        return `<div class="ai-sql">
            <div class="ai-sql-head"><span class="ai-badge">${escape(script.type)}</span><strong>${escape(script.title)}</strong>
                <button type="button" class="ai-icon-btn" data-act="copy" ${data} title="SQL 복사" aria-label="SQL 복사"><i class="far fa-copy"></i></button>
                <button type="button" class="ai-icon-btn" data-act="download" ${data} title="파일로 받기" aria-label="파일로 받기"><i class="fas fa-download"></i></button>
            </div>
            <div class="ai-sql-meta">실행할 곳: ${escape(script.datasource)}${script.description ? '<br>' + escape(script.description) : ''}</div>
            ${script.destructive ? '<div class="ai-sql-warn"><i class="fas fa-exclamation-triangle"></i> 기존 데이터나 구조를 지우거나 바꾸는 문장이 있습니다. 백업한 뒤 실행해주세요.</div>' : ''}
            <pre>${escape(script.sql)}</pre></div>`;
    }

    function renderDraft() {
        const $draft = $('#aiDraft').empty();
        if(!DRAFT || RUNNING || DRAFT.changes.length === 0) {
            const last = MESSAGES[MESSAGES.length - 1];
            if(!RUNNING && last && last.role === 'ASSISTANT' && last.status === 'DONE') {
                $draft.html('<div class="ai-draft-none">적용할 변경이 없습니다.</div>');
            }
            return;
        }
        const errors = DRAFT.issues.filter(issue => issue.level === 'ERROR');
        const warnings = DRAFT.issues.length - errors.length;
        const items = DRAFT.changes.map(change => {
            const name = `${KIND_LABELS[change.kind] || change.kind} ${change.id}`;
            return `<li><span class="ai-badge ai-badge-${change.action === 'CREATE' ? 'create' : 'update'}">${escape(ACTION_LABELS[change.action] || change.action)}</span><span title="${escape(name)}">${escape(name)}</span></li>`;
        }).join('');
        $draft.html(`<div class="ai-draft">
            <div class="ai-draft-head">적용 전 초안 ${DRAFT.changes.length}건</div>
            <ul class="ai-draft-list">${items}</ul>
            ${errors.length ? `<div class="ai-draft-issue is-error">오류 ${errors.length}건이 있어 적용할 수 없습니다. ${escape(errors[0].message)}</div>` : ''}
            ${!errors.length && warnings ? `<div class="ai-draft-issue" title="${escape(DRAFT.issues.map(issue => issue.message).join('\n'))}">경고 ${warnings}건: ${escape(DRAFT.issues[0].message)}</div>` : ''}
            ${DRAFT.conflicts.length ? '<div class="ai-draft-issue">초안을 만든 뒤 저장된 내용이 바뀌었습니다.</div>' : ''}
            <div class="ai-draft-foot">
                <button type="button" class="ai-btn" data-act="diff">변경 내용</button>
                <button type="button" class="ai-btn" data-act="preview">미리보기</button>
                <button type="button" class="ai-btn" data-act="discard">버리기</button>
                <button type="button" class="ai-btn ai-btn-primary" data-act="apply" ${errors.length ? 'disabled' : ''}>적용</button>
            </div></div>`);
    }

    function renderComposer() {
        renderRetention();
        renderDocuments();
        $('#aiSend').prop('disabled', BUSY || !!UPLOADING || !OBJECT)
            .attr({title: RUNNING ? '중지' : '보내기', 'aria-label': RUNNING ? '중지' : '보내기'})
            .children('i').attr('class', RUNNING ? 'fas fa-stop' : 'fas fa-arrow-up');
    }

    // 이스케이프한 글에서 코드, 굵게, 목록, 제목, 문단만 태그로 바꾼다. 링크와 이미지는 만들지 않는다
    function markdown(text) {
        const inline = (line) => line.split(/(`[^`]+`)/).map(part => /^`[^`]+`$/.test(part)
            ? `<code>${part.slice(1, -1)}</code>` : part.replace(/\*\*(.+?)\*\*/g, '<strong>$1</strong>')).join('');
        let html = '', list = null, code = null, paragraph = [];
        const flush = () => {
            if(paragraph.length) html += `<p>${paragraph.join('<br>')}</p>`;
            if(list) html += `</${list}>`;
            paragraph = [];
            list = null;
        };
        escape(text).split('\n').forEach(function(line) {
            if(/^\s*```/.test(line)) {
                if(code === null) {
                    flush();
                    code = [];
                }
                else {
                    html += `<pre><code>${code.join('\n')}</code></pre>`;
                    code = null;
                }
                return;
            }
            if(code !== null) {
                code.push(line);
                return;
            }
            const item = line.match(/^\s*([-*]|\d+\.)\s+(.*)$/);
            if(item) {
                const tag = /\d/.test(item[1]) ? 'ol' : 'ul';
                if(list !== tag) {
                    flush();
                    html += `<${tag}>`;
                    list = tag;
                }
                html += `<li>${inline(item[2])}</li>`;
                return;
            }
            if(!line.trim()) {
                flush();
                return;
            }
            if(list) {
                flush();
            }
            const heading = line.match(/^#{1,6}\s+(.*)$/);
            paragraph.push(heading ? `<strong>${inline(heading[1])}</strong>` : inline(line));
        });
        if(code !== null) {
            html += `<pre><code>${code.join('\n')}</code></pre>`;
        }
        flush();
        return html;
    }

    /* ================= SQL 스크립트 ================= */

    function scriptOf(button) {
        const message = MESSAGES.find(row => row.id === $(button).data('message'));
        return message.scripts[$(button).data('index')];
    }

    function copyScript(script) {
        const done = () => App.toast.success('SQL 을 복사했습니다');
        const fallback = () => {
            // http 접속이면 클립보드 API 를 쓸 수 없다
            const $area = $('<textarea style="position:fixed;opacity:0"></textarea>').val(script.sql).appendTo('body').trigger('select');
            const copied = document.execCommand('copy');
            $area.remove();
            copied ? done() : App.toast.warning('복사하지 못했습니다', '[파일로 받기] 를 써주세요.');
        };
        if(navigator.clipboard && window.isSecureContext) {
            navigator.clipboard.writeText(script.sql).then(done).catch(fallback);
        }
        else {
            fallback();
        }
    }

    function downloadScript(script) {
        const url = URL.createObjectURL(new Blob([script.sql + '\n'], {type: 'text/plain;charset=utf-8'}));
        $('<a></a>').attr({href: url, download: script.title.replace(/[\\/:*?"<>|\s]+/g, '_') + '.sql'})[0].click();
        setTimeout(() => URL.revokeObjectURL(url), 1000);
    }

    /* ================= 설정 ================= */

    function setSetting(setting) {
        SETTING = setting;
        $('#aiModel').text(setting.configured ? setting.model : 'AI 설정 필요').attr('title', setting.configured ? setting.model : '');
        $('#aiSetting').toggleClass('d-none', !setting.editable);
        render();
    }

    function loadSetting() {
        request('GET', '/setting').done(setSetting).fail(xhr => App.toast.fromError(xhr, 'AI 설정을 불러오지 못했습니다'));
    }

    function openSetting() {
        if(!SETTING) {
            return;
        }
        if(!SETTING.editable) {
            App.toast.warning('AI 설정이 필요합니다', '애플리케이션 관리자에게 등록을 요청해주세요.');
            return;
        }
        $('#aiProvider').empty();
        SETTING.providers.forEach(provider => $('<option></option>').val(provider.code).text(provider.label).appendTo('#aiProvider'));
        $('#aiProvider').val(SETTING.provider || SETTING.providers[0].code);
        $('#aiSettingDelete').toggleClass('d-none', !SETTING.configured);
        changeProvider();
        $('#aiTemporaryOnly').prop('checked', SETTING.temporaryOnly);
        $('#aiTemporaryOnlyHelp').text(`켜면 사용자가 대화를 보관할 수 없고, 모든 대화와 적용하지 않은 초안을 마지막 사용 ${temporaryText()}합니다. 이미 있는 대화는 켠 때부터 시간을 셉니다.`);
        $('#aiSettingModal').modal('show');
    }

    function changeProvider() {
        const provider = SETTING.providers.find(row => row.code === $('#aiProvider').val());
        const saved = SETTING.provider === provider.code;
        $('#aiApiKey').val('').attr('placeholder', saved ? `저장됨 (${SETTING.keyHint}). 바꿀 때만 입력` : 'API 키');
        $('#aiModelInput').val(saved ? SETTING.model : provider.defaultModel || '').attr('placeholder', '[목록] 에서 고르거나 모델 ID 입력');
        $('#aiModelList').empty();
    }

    const settingForm = () => ({provider: $('#aiProvider').val(), model: $('#aiModelInput').val(), apiKey: $('#aiApiKey').val(), temporaryOnly: $('#aiTemporaryOnly').prop('checked')});

    function loadModels() {
        const done = App.toast.busyButton($('#aiModelLoad')[0]);
        request('POST', '/models', settingForm()).done(function(models) {
            $('#aiModelList').empty();
            models.forEach(model => $('<option></option>').val(model).appendTo('#aiModelList'));
            App.toast.success(`모델 ${models.length}개를 불러왔습니다`, '모델 칸을 비우고 누르면 전체 목록이 보입니다.');
            $('#aiModelInput').trigger('focus');
        }).fail(xhr => App.toast.fromError(xhr, '모델을 불러오지 못했습니다')).always(done);
    }

    async function saveSetting() {
        if($('#aiTemporaryOnly').prop('checked') && !SETTING.temporaryOnly && !(await App.confirm({title: '임시 대화만 허용할까요?', confirmText: '허용',
            message: `이 애플리케이션 모든 사용자의 대화와 적용하지 않은 초안이 마지막 사용 ${temporaryText()}됩니다.`}))) {
            return;
        }
        const done = App.toast.busyButton($('#aiSettingSave')[0]);
        request('PUT', '/setting', settingForm()).done(function(setting) {
            $('#aiSettingModal').modal('hide');
            App.toast.success('AI 설정을 저장했습니다');
            setSetting(setting);
            if(OBJECT) {
                load(0);
            }
        }).fail(xhr => App.toast.fromError(xhr, '저장하지 못했습니다')).always(done);
    }

    async function deleteSetting() {
        if(!(await App.confirm({title: 'AI 설정을 삭제할까요?', message: '저장된 API 키를 지웁니다. 다시 등록할 때까지 AI Chat 을 쓸 수 없습니다.', confirmText: '삭제', danger: true}))) {
            return;
        }
        request('DELETE', '/setting').done(function(setting) {
            $('#aiSettingModal').modal('hide');
            setSetting(setting);
        }).fail(xhr => App.toast.fromError(xhr, '삭제하지 못했습니다'));
    }

    /* ================= 이벤트 ================= */

    const ACTIONS = {
        setting: openSetting, apply: apply, discard: discard, preview: preview, diff: openDiff, removeDocument: removeDocument,
        example: el => $('#aiInput').val($(el).text()).trigger('focus'),
        copy: el => copyScript(scriptOf(el)),
        download: el => downloadScript(scriptOf(el))
    };

    $(function() {
        $('.vb-left-tab').on('click', function() { selectTab($(this).data('tab')); });
        $('#ai-chat-panel').on('click', '[data-act]', function() { ACTIONS[$(this).data('act')](this); });
        $('#aiSend').on('click', () => RUNNING ? cancel() : send());
        $('#aiInput').on('keydown', function(e) {
            // 한글을 조합하는 중의 Enter 는 글자를 마치는 것이다
            if(e.key === 'Enter' && !e.shiftKey && !e.originalEvent.isComposing) {
                e.preventDefault();
                send();
            }
        });
        $('#aiAttach').on('click', () => $('#aiFile').trigger('click'));
        $('#aiFile').on('change', function() {
            const files = Array.from(this.files);
            // 같은 파일을 다시 골라도 change 가 나게 한다
            this.value = '';
            attach(files);
        });
        // 컴포넌트를 끄는 것과 구분해 파일일 때만 받는다
        const hasFiles = e => Array.from(e.originalEvent.dataTransfer?.types || []).includes('Files');
        $('#ai-chat-panel').on('dragover', function(e) {
            if(hasFiles(e)) {
                e.preventDefault();
                $(this).addClass('is-dropping');
            }
        }).on('dragleave', function(e) {
            if(!this.contains(e.relatedTarget)) {
                $(this).removeClass('is-dropping');
            }
        }).on('drop', function(e) {
            $(this).removeClass('is-dropping');
            if(hasFiles(e)) {
                e.preventDefault();
                attach(Array.from(e.originalEvent.dataTransfer.files));
            }
        });
        $('#aiRetentionMenu').on('click', '.ai-retention-item', function() { changeRetention($(this).data('temporary')); });
        $('#aiClear').on('click', clear);
        $('#aiSetting').on('click', openSetting);
        $('#aiProvider').on('change', changeProvider);
        $('#aiModelLoad').on('click', loadModels);
        $('#aiSettingSave').on('click', saveSetting);
        $('#aiSettingDelete').on('click', deleteSetting);

        $(document).on('vb:content-loaded vb:content-saved', function() {
            BASELINE = canvasText();
            if(OPENED && OBJECT !== (CURRENT_OBJECT && CURRENT_OBJECT.objectCode)) {
                openConversation();
            }
        });
    });
})(jQuery);
