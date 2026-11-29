/**
 * Image(이미지): 링크(src)로 이미지를 보여준다.
 *
 * 링크는 템플릿이다. #{컬럼} 자리는 dataProvider(= 워크플로우 응답 메시지 ID)로 받은 데이터의
 * 행(rowIndex 번째, 기본 첫 행) 값으로 바뀐다. path 와 쿼리 파라미터 어디에든 쓸 수 있다.
 *   예) /app1/image/profile/#{userId}
 *       https://cdn.example.com/goods/#{goodsCd}.png?w=#{width}&v=#{updatedAt}
 *  - 치환 값은 기본으로 URL 인코딩한다(encodeValue). 단, 링크 전체가 #{컬럼} 하나뿐이면
 *    그 값을 완성된 URL 로 보고 인코딩하지 않는다 (예: #{imageUrl}).
 *  - 값이 비어 있는 자리가 있거나 이미지를 못 불러오면 대체 이미지(fallbackSrc), 그것도 없으면 빈 상태를 보여준다.
 *  - 대체 텍스트(alt)도 같은 템플릿 규칙(인코딩 없음)을 따른다.
 *  - 빌더에서는 previewParams(JSON 객체)를 데이터 대신 넣어 미리보기 한다.
 */
class VbImage extends ViewObject {
    constructor(optionPanel) {
        super(optionPanel);
        this.optionPanel = optionPanel;
    }

    componentId() {
        return 'image';
    }

    componentOptions() {
        return {
            id: 'image' + super.getComponentIdNumber(),
            dataProvider: '',
            src: '',
            alt: '',
            fallbackSrc: '',
            rowIndex: '',
            encodeValue: true,
            previewParams: '',
            width: '200px',
            height: '',
            objectFit: 'contain',
            align: 'left',
            borderRadius: '',
            border: false
        };
    }

    static PLACEHOLDER() {
        return /#\{\s*([^}\s]+)\s*\}/g;
    }

    static escape(text) {
        return String(text == null ? '' : text)
            .replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;')
            .replace(/"/g, '&quot;').replace(/'/g, '&#39;');
    }

    static hasPlaceholder(template) {
        return VbImage.PLACEHOLDER().test(template || '');
    }

    /**
     * 템플릿의 #{컬럼} 자리를 row 값으로 바꾼다.
     * 값이 없는(null/undefined/빈 문자열) 자리가 하나라도 있으면 null (= 링크를 만들 수 없음).
     * 컬럼명은 a.b 처럼 점으로 중첩 객체를 가리킬 수 있다.
     */
    static resolve(template, row, encode) {
        template = (template || '').trim();
        if (!template) return null;

        const whole = template.match(/^#\{\s*([^}\s]+)\s*\}$/);
        let missing = false;

        const result = template.replace(VbImage.PLACEHOLDER(), (m, key) => {
            const value = VbImage.valueOf(row, key);
            if (value == null || value === '') {
                missing = true;
                return '';
            }
            const text = String(value);
            return (encode && !whole) ? encodeURIComponent(text) : text;
        });

        return missing ? null : result;
    }

    static valueOf(row, key) {
        if (!row || typeof row !== 'object') return null;
        if (Object.prototype.hasOwnProperty.call(row, key)) return row[key];

        let cur = row;
        for (const part of key.split('.')) {
            if (cur == null || typeof cur !== 'object') return null;
            cur = cur[part];
        }
        return cur;
    }

    static rowOf(data, rowIndex) {
        if (data == null) return null;
        if (!Array.isArray(data)) return data;

        const index = parseInt(rowIndex, 10);
        return data[isNaN(index) || index < 0 ? 0 : index] || null;
    }

    static parsePreview(text) {
        if (!text || !String(text).trim()) return {};
        try {
            const value = JSON.parse(text);
            return value && typeof value === 'object' && !Array.isArray(value) ? value : {};
        } catch (e) {
            return {};
        }
    }

    // 감싸는 박스: 크기/정렬/모양. 이미지 자체는 박스를 채운다
    static applyBox($box, options) {
        const margin = {left: '0 auto 0 0', center: '0 auto', right: '0 0 0 auto'}[options.align] || '0 auto 0 0';

        $box.css({
            width: options.width || '100%',
            height: options.height || '',
            margin: margin,
            borderRadius: options.borderRadius || ''
        });
        $box.toggleClass('has-height', !!options.height);
        $box.toggleClass('has-border', !!options.border);

        $box.children('img').css({
            objectFit: options.objectFit || 'contain',
            borderRadius: options.borderRadius || ''
        });
    }

    static css() {
        return `
            .vb-image {
                position: relative;
                display: block;
                max-width: 100%;
                box-sizing: border-box;
                overflow: hidden;
                line-height: 0;
            }
            .vb-image.has-border {
                border: 1px solid #ebebeb;
            }
            .vb-image > img {
                display: block;
                width: 100%;
                height: auto;
            }
            .vb-image.has-height > img {
                height: 100%;
            }
            .vb-image-empty {
                display: none;
                align-items: center;
                justify-content: center;
                width: 100%;
                height: 100%;
                min-height: 96px;
                background: #f5f5f5;
                color: #c4c4c4;
                font-size: 28px;
                line-height: 1;
            }
            .vb-image.is-empty > img {
                display: none;
            }
            .vb-image.is-empty > .vb-image-empty {
                display: flex;
            }
        `;
    }

    static mountRuntimeStyle() {
        if (VbImage.__runtimeStyleMounted) return;

        const styleEl = document.createElement('style');
        styleEl.textContent = VbImage.css();
        document.head.appendChild(styleEl);

        VbImage.__runtimeStyleMounted = true;
    }

    static inner() {
        return `
            <img alt="" draggable="false">
            <div class="vb-image-empty"><i class="far fa-image"></i></div>
        `;
    }

    /**
     * $box 안의 이미지를 row 기준으로 다시 그린다.
     * 링크를 못 만들면 대체 이미지, 그것도 없으면 빈 상태.
     */
    static show($box, options, row) {
        const $img = $box.children('img');
        const encode = options.encodeValue !== false;
        const src = VbImage.resolve(options.src, row, encode);
        const fallback = (options.fallbackSrc || '').trim();
        const alt = VbImage.resolve(options.alt, row, false);

        $img.attr('alt', alt || '');
        $img.off('error.vbImage');

        const setEmpty = () => {
            $img.removeAttr('src');
            $box.addClass('is-empty');
        };

        const target = src || fallback;
        if (!target) {
            setEmpty();
            return;
        }

        $img.on('error.vbImage', function() {
            // 원래 링크가 실패하면 대체 이미지 한 번만 시도한다
            if (fallback && $img.attr('src') !== fallback) {
                $img.attr('src', fallback);
            }
            else {
                $img.off('error.vbImage');
                setEmpty();
            }
        });

        $box.removeClass('is-empty');
        if ($img.attr('src') !== target) {
            $img.attr('src', target);
        }
    }

/* =======================================
 * Runtime Component Setting
 * ======================================= */
    renderRuntime(options, children) {
        VbImage.mountRuntimeStyle();

        const $el = $(`
            <div id="${VbImage.escape(options.id)}" dataProvider="${VbImage.escape(options.dataProvider)}" class="vb-image is-empty">
                ${VbImage.inner()}
            </div>
        `);
        VbImage.applyBox($el, options);
        return $el;
    }

    scriptRuntime(el, options) {
        const $el = $("#" + options.id);
        let current = null;

        const render = (data) => {
            current = data;
            VbImage.show($el, options, VbImage.rowOf(data, options.rowIndex));
        };

        // 이미 받아둔 메시지가 있으면 그걸로, 없으면 (#{} 가 없는 고정 링크라면 그대로) 그린다
        const messages = VB.globalVariable.getMessage() || {};
        render(options.dataProvider ? messages[options.dataProvider] : null);

        $el.attr('dataProvider', options.dataProvider)
            .on('clearData', function() {
                render(null);
            })
            .on('getData', function() {
                return current == null ? [{}] : (Array.isArray(current) ? current : [current]);
            })
            .on('setData', function(e, data) {
                VB.globalVariable.setMessage(options.dataProvider, data);
            })
            .on('bindData', function(e, data) {
                VB.globalVariable.setMessage(options.dataProvider, data);
                render(data);
            });
    }

/* =======================================
 * Builder Component Setting
 * ======================================= */
    renderBuilder(options) {
        const $el = $(`
            <div id="${VbImage.escape(options.id)}" class="component vb-item vb-image is-empty" data-type="${this.componentId()}">
                ${super.componentDeleteBtn()}
                ${VbImage.inner()}
            </div>
        `);
        this.refreshBuilder($el, options);
        return $el;
    }

    // 옵션을 바꾸면 미리보기를 다시 그린다 (#{} 자리는 미리보기 값으로 채운다)
    refreshBuilder($el, options) {
        VbImage.applyBox($el, options);
        VbImage.show($el, options, VbImage.parsePreview(options.previewParams));
    }

    styleBuilder() {
        return VbImage.css() + `
            .vb-item[data-type="${this.componentId()}"] {
                overflow: visible;
            }
            .vb-item[data-type="${this.componentId()}"] > img,
            .vb-item[data-type="${this.componentId()}"] > .vb-image-empty {
                pointer-events: none;
            }
            .vb-item[data-type="${this.componentId()}"] > .vb-image-empty {
                border: 1px dashed #d4d4d4;
            }
        `;
    }

/* =======================================
 * Option Panel Setting
 * ======================================= */
    optionPanelView($panel, options) {
        $panel.append(this.optionPanel.sectionTitle('기본'));
        $panel.append(this.optionPanel.input('component-id', {label: '컴포넌트명', size: 'col-6', enabled: false}));

        let $rowId = this.optionPanel.row();
        $rowId.append(this.optionPanel.input('id', {label: 'ID', size: 'col-6'}));
        $rowId.append(this.optionPanel.input('dataProvider', {label: 'dataProvider', size: 'col-6', placeholder: '링크에 #{} 를 쓸 때'}));
        $panel.append($rowId);

        $panel.append(this.optionPanel.sectionTitle('이미지 링크'));
        let $rowSrc = this.optionPanel.row();
        $rowSrc.append(this.optionPanel.input('src', {label: '링크', size: 'col-12', placeholder: '/app/image/profile/#{userId}?w=#{width}'}));
        $rowSrc.append(this.optionPanel.input('fallbackSrc', {label: '대체 이미지 링크', size: 'col-12', placeholder: '값이 없거나 못 불러올 때'}));
        $rowSrc.append(this.optionPanel.input('alt', {label: '대체 텍스트(alt)', size: 'col-6', placeholder: '#{userName} 사진'}));
        $rowSrc.append(this.optionPanel.input('rowIndex', {label: '사용할 행', size: 'col-6', placeholder: '0 (첫 행)'}));
        $rowSrc.append(this.optionPanel.toggle('encodeValue', {label: '치환 값 URL 인코딩', size: 'col-12'}));
        $rowSrc.append(this.optionPanel.input('previewParams', {label: '미리보기 값 (빌더 전용, JSON)', size: 'col-12', placeholder: '{"userId": "1", "width": 200}'}));
        $panel.append($rowSrc);

        $panel.append(this.optionPanel.sectionTitle('크기 / 모양'));
        let $rowSize = this.optionPanel.row();
        $rowSize.append(this.optionPanel.input('width', {label: '넓이', size: 'col-6', placeholder: '200px, 100%'}));
        $rowSize.append(this.optionPanel.input('height', {label: '높이', size: 'col-6', placeholder: '비우면 비율대로'}));
        $rowSize.append(this.optionPanel.select('objectFit', {label: '맞춤', size: 'col-6', options: `
                <option value="contain">contain (전체 보이기)</option>
                <option value="cover">cover (꽉 채우기)</option>
                <option value="fill">fill (늘이기)</option>
                <option value="none">none (원본 크기)</option>
                <option value="scale-down">scale-down</option>
            `}));
        $rowSize.append(this.optionPanel.select('align', {label: '정렬', size: 'col-6', options: `
                <option value="left">왼쪽</option>
                <option value="center">가운데</option>
                <option value="right">오른쪽</option>
            `}));
        $rowSize.append(this.optionPanel.input('borderRadius', {label: '모서리 둥글기', size: 'col-6', placeholder: '8px, 50%'}));
        $rowSize.append(this.optionPanel.toggle('border', {label: '테두리', size: 'col-6'}));
        $panel.append($rowSize);

        this.appendHelp($panel, 'src',
            '<b>#{컬럼}</b> 자리는 dataProvider 로 받은 데이터(기본 첫 행)의 값으로 바뀝니다. path, 쿼리 파라미터 어디든 쓸 수 있습니다.<br>'
            + '예) <code>/app1/image/profile/#{userId}</code>, <code>https://cdn.example.com/#{goodsCd}.png?v=#{updatedAt}</code><br>'
            + '값이 비어 있는 자리가 있으면 대체 이미지를 보여줍니다. 링크 전체가 <code>#{imageUrl}</code> 하나면 값을 완성된 URL 로 그대로 씁니다.');
        this.appendHelp($panel, 'encodeValue',
            '켜면 치환 값을 encodeURIComponent 로 인코딩합니다(공백, 한글, /, ? 등). 값에 경로(a/b)를 그대로 넣으려면 끄세요.');
        this.appendHelp($panel, 'rowIndex', '데이터가 여러 행일 때 링크에 쓸 행 번호(0부터).');
        this.appendHelp($panel, 'previewParams', '빌더 캔버스에서만 #{} 자리를 이 값으로 채워 미리 봅니다. 실제 화면에는 쓰이지 않습니다.');
    }

    // 필드 라벨 옆에 ? 도움말 아이콘을 붙인다 (HelpTooltip.js 가 body 에 위임해 둔 툴팁)
    appendHelp($panel, key, html) {
        const $label = $panel.find(`label[for="${this.optionPanel.elementId(key)}"]`).first();
        if (!$label.length) return;

        $label.append(` <span class="help-icon" tabindex="0" role="button" aria-label="도움말">?<span class="help-content">${html}</span></span>`);
    }

    static inputFields() {
        return ['id', 'dataProvider', 'src', 'fallbackSrc', 'alt', 'rowIndex', 'previewParams',
            'width', 'height', 'objectFit', 'align', 'borderRadius'];
    }

    static toggleFields() {
        return ['encodeValue', 'border'];
    }

    optionPanelScript($el, options) {
        this.optionPanel.setValue('component-id', this.componentId());
        for (const key of VbImage.inputFields()) {
            this.optionPanel.setValue(key, options[key] == null ? '' : options[key]);
        }
        for (const key of VbImage.toggleFields()) {
            // encodeValue 는 저장된 값이 없으면(예전 데이터) 켜진 것으로 본다
            this.optionPanel.check(key, key === 'encodeValue' ? options[key] !== false : !!options[key]);
        }
    }

    optionPanelEvent($el, options, componentFactory) {
        for (const key of VbImage.inputFields()) {
            const handler = (e) => {
                super.changeOptionValue($el, options, key, $(e.target).val());
                if (key === 'id' || key === 'dataProvider') {
                    return;
                }
                this.refreshBuilder($el, options);
            };

            if (key === 'objectFit' || key === 'align') {
                this.optionPanel.changeEvent(key, handler);
            }
            else {
                this.optionPanel.inputEvent(key, handler);
            }
        }

        for (const key of VbImage.toggleFields()) {
            this.optionPanel.changeEvent(key, (e) => {
                super.changeOptionValue($el, options, key, $(e.target).is(':checked'));
                this.refreshBuilder($el, options);
            });
        }
    }
}
