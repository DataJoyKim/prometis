class Input extends ViewObject {
    constructor(optionPanel) {
        super(optionPanel);
        this.optionPanel = optionPanel;
    }

    componentId() {
        return 'input';
    }

    componentOptions() {
        return {
           id:this.componentId() + super.getComponentIdNumber(),
           field:'',
           size:'col-auto',
           mobileSize:'col-12',
           width:'250px',
           label:'Label',
           labelWidth:'120px',
           horizontal:true,
           editable:true,
           hidden:false,
           placeholder:'',
           required:false,
           validType:'',
           pattern:'',
           invalidMessage:''
       };
    }

/* =======================================
 * Element Define
 * ======================================= */
    element(options, isBuilder) {
        // 빌더 캔버스는 PC 크기로 보여준다
        const sizeClass = isBuilder ? options.size : super.responsiveSize(options);
        let $el = $(`<div class="form-group ui-field ${sizeClass}"></div>`);
        if(isBuilder) {
            $el.addClass('component');
            $el.addClass('vb-item');
            $el.attr('data-type', this.componentId());
            $el.append(super.componentDeleteBtn());
        }

        if(options.width) {
            $el.css('width', options.width);
        }

        if(options.horizontal) {
            $el.addClass('d-flex');
        }

        super.markRequired($el, options);

        if(options.hidden) {
            if(!isBuilder) {
                $el.removeClass('d-flex');
                $el.addClass('d-none');
            }
        }

        let $labelEL = $(`<label for="${options.id}">${options.label}</label>`);
        $labelEL.css('margin-right','20px');

        if(options.labelWidth) {
            $labelEL.css('width', options.labelWidth);
        }

        if(options.label) {
            $el.append($labelEL);
        }
        else {
            if(isBuilder) {
                $labelEL.prop('hidden',true);
                $el.append($labelEL);
            }
        }

        let $inputEl = $(`<input type="text" class="form-control form-control-sm rounded-1" id="${options.id}" >`);
        $inputEl.attr('placeholder'  , options.placeholder || '');
        $inputEl.attr('autocomplete' , 'off');
        $inputEl.attr('data-watch'   , 'true');
        $inputEl.prop('spellcheck'   , false);

        if(!options.editable) {
            $inputEl.prop('readOnly', true);
        }

        $el.append($inputEl);

        return $el;
    }

/* =======================================
 * Runtime Component Setting
 * ======================================= */
    renderRuntime(options, children) {
        const $el = this.element(options, false);
        super.linkField($el.children('input'), options, {
            validate: (value) => this.validateType(options, value)
        });

        return $el;
    }

    scriptRuntime(el, options) {}

    // 형식(validType)이 맞지 않으면 오류 문구를 돌려준다
    validateType(options, value) {
        const text = String(value);
        let isValid = true;
        let message = '형식이 올바르지 않습니다.';

        if(options.validType === 'number') {
            isValid = /^[+-]?(\d+(\.\d+)?|\.\d+)$/.test(text.trim());
            message = '숫자만 입력해 주세요.';
        }
        else if(options.validType === 'email') {
            isValid = /^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(text.trim());
            message = '이메일 형식이 올바르지 않습니다.';
        }
        else if(options.validType === 'pattern' && options.pattern) {
            try {
                // 일부만 맞는 값이 통과하지 않게 전체를 비교한다
                isValid = new RegExp(`^(?:${options.pattern})$`).test(text);
            }
            catch(e) {
                console.error(`[${options.id}] 정규식 '${options.pattern}' 이 잘못되어 형식을 검사하지 않습니다.`, e);
            }
        }

        return isValid ? null : (options.invalidMessage || message);
    }

/* =======================================
 * Builder Component Setting
 * ======================================= */
    renderBuilder(options) {
        return this.element(options, true);
    }

    styleBuilder() {
        return `
            .vb-item[data-type="${this.componentId()}"] {
                padding: 10px;
                height: auto;
                margin: 0 !important;
                border-radius: 6px;
                transition: background-color .12s ease;
            }
            .vb-item[data-type="${this.componentId()}"]:hover {
                background-color: #fafafa;
            }
        `;
    }

    getElement($el) {
        return {
            inputEl:$el.children("input"),
            labelEl:$el.children("label")
        }
    }

/* =======================================
 * Option Panel Setting
 * ======================================= */
    optionValidType() {
        return `
            <option value="">없음</option>
            <option value="number">숫자</option>
            <option value="email">이메일</option>
            <option value="pattern">정규식</option>
        `;
    }

    optionPanelView($panel, options) {
        $panel.append(this.optionPanel.sectionTitle('기본'));
        $panel.append(this.optionPanel.input('component-id',{label:'컴포넌트명', size:'col-6', enabled:false}));
        $panel.append(this.optionPanel.input('id',{label:'ID', size:'col-6'}));
        $panel.append(this.optionPanel.input('field',{label:'필드명', size:'col-12', placeholder:'Form 데이터의 컬럼명 (영문)'}));
        $panel.append(this.optionPanel.select('size',{label:'PC 크기', size:'col-6', options:this.optionPanel.optionSize()}));
        $panel.append(this.optionPanel.select('mobileSize',{label:'모바일 크기', size:'col-6', options:this.optionPanel.optionSize()}));
        $panel.append(this.optionPanel.input('width',{label:'width', size:'col-12'}));
        $panel.append(this.optionPanel.input('placeholder',{label:'placeholder', size:'col-12', placeholder:'입력칸이 비었을 때 보이는 안내 문구'}));

        $panel.append(this.optionPanel.sectionTitle('라벨'));
        $panel.append(this.optionPanel.input('label',{label:'라벨', size:'col-6'}));
        $panel.append(this.optionPanel.input('labelWidth',{label:'라벨 width', size:'col-6'}));
        $panel.append(this.optionPanel.toggle('horizontal',{label:'수평배치', size:'col-12'}));

        $panel.append(this.optionPanel.sectionTitle('동작'));
        $panel.append(this.optionPanel.toggle('editable',{label:'editable', size:'col-12'}));
        $panel.append(this.optionPanel.toggle('hidden',{label:'hidden', size:'col-12'}));

        $panel.append(this.optionPanel.sectionTitle('검증'));
        $panel.append(this.optionPanel.toggle('required',{label:'필수 입력 (필드명 필요)', size:'col-12'}));
        $panel.append(this.optionPanel.select('validType',{label:'형식', size:'col-6', options:this.optionValidType()}));
        $panel.append(this.optionPanel.input('pattern',{label:'정규식', size:'col-6', placeholder:'형식이 정규식일 때'}));
        $panel.append(this.optionPanel.input('invalidMessage',{label:'형식 오류 문구', size:'col-12', placeholder:'미입력시 기본 문구'}));
    }

    optionPanelScript($el, options) {
        this.optionPanel.setValue('component-id',this.componentId());
        this.optionPanel.setValue('id',options.id);
        this.optionPanel.setValue('field',options.field);
        this.optionPanel.setValue('size',options.size);
        this.optionPanel.setValue('mobileSize',super.mobileSize(options));
        this.optionPanel.setValue('width',options.width);
        this.optionPanel.setValue('placeholder',options.placeholder);
        this.optionPanel.setValue('labelWidth',options.labelWidth);
        this.optionPanel.setValue('label',options.label);
        this.optionPanel.check('horizontal',options.horizontal);
        this.optionPanel.check('editable',options.editable);
        this.optionPanel.check('hidden',options.hidden);
        this.optionPanel.check('required',!!options.required);
        this.optionPanel.setValue('validType',options.validType || '');
        this.optionPanel.setValue('pattern',options.pattern);
        this.optionPanel.setValue('invalidMessage',options.invalidMessage);
    }

    optionPanelEvent($el, options, componentFactory) {
        const {inputEl, labelEl} = this.getElement($el);

        this.optionPanel.inputEvent('field',(e) => {
            super.changeOptionValue($el, options, 'field', $(e.target).val().trim());
        });

        this.optionPanel.inputEvent('id',(e) => {
            super.changeOptionValue($el, options, 'id', $(e.target).val());
        });

        this.optionPanel.changeEvent('size',(e) => {
            super.changeOptionValue($el, options, 'size', $(e.target).val());
            super.changeSize($el, options.size);
            this.optionPanel.setValue('mobileSize',super.mobileSize(options));
        });

        this.optionPanel.changeEvent('mobileSize',(e) => {
            super.changeOptionValue($el, options, 'mobileSize', $(e.target).val());
        });

        this.optionPanel.inputEvent('width',(e) => {
            super.changeOptionValue($el, options, 'width', $(e.target).val());
            $el.css('width',options.width);
        });

        this.optionPanel.inputEvent('placeholder',(e) => {
            super.changeOptionValue($el, options, 'placeholder', $(e.target).val());
            inputEl.attr('placeholder', options.placeholder);
        });

        this.optionPanel.inputEvent('label',(e) => {
            super.changeOptionValue($el, options, 'label', $(e.target).val());
            labelEl.text(options.label);
            labelEl.prop('hidden', (options.label) ? false : true);
        });

        this.optionPanel.inputEvent('labelWidth',(e) => {
            super.changeOptionValue($el, options, 'labelWidth', $(e.target).val());
            labelEl.css('width',options.labelWidth);
        });

        this.optionPanel.changeEvent('horizontal',(e) => {
            $el.removeClass('d-flex');
            let value = $(e.target).is(':checked');

            super.changeOptionValue($el, options, 'horizontal', value);
            if(value) {
                $el.addClass('d-flex');
            }
        });

        this.optionPanel.changeEvent('required',(e) => {
            super.changeOptionValue($el, options, 'required', $(e.target).is(':checked'));
            super.markRequired($el, options);
        });

        this.optionPanel.changeEvent('validType',(e) => {
            super.changeOptionValue($el, options, 'validType', $(e.target).val());
        });

        this.optionPanel.inputEvent('pattern',(e) => {
            super.changeOptionValue($el, options, 'pattern', $(e.target).val().trim());
        });

        this.optionPanel.inputEvent('invalidMessage',(e) => {
            super.changeOptionValue($el, options, 'invalidMessage', $(e.target).val().trim());
        });

        this.optionPanel.changeEvent('hidden',(e) => {
            let value = $(e.target).is(':checked');

            super.changeOptionValue($el, options, 'hidden', value);
            $el.prop('hidden', value);
        });

        this.optionPanel.changeEvent('editable',(e) => {
            let value = $(e.target).is(':checked');

            super.changeOptionValue($el, options, 'editable', value);
            inputEl.prop('readOnly', !value);
        });
    }
}