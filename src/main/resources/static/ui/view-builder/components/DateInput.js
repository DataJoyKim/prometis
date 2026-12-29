class DateInput extends ViewObject {
    constructor(optionPanel) {
        super(optionPanel);
        this.optionPanel = optionPanel;
    }

    componentId() {
        return 'date-input';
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
           required:false,
           validateFormat:true,
           minField:'',
           format:'YYYY-MM-DD',
           placeholder:'',
           useToday:false,
           useIcon:true,
           directInput:false
       };
    }

/* =======================================
 * Format
 * 화면에 표시되는 문자열이자 달력에서 값을 가져올 때 쓰는 포맷(moment 토큰).
 * 시/분/초 토큰이 들어있으면 달력에 시간 선택 영역을 함께 띄운다.
 * ======================================= */
    static FORMATS = [
        'YYYY-MM-DD',
        'YYYY.MM.DD',
        'YYYY/MM/DD',
        'YYYYMMDD',
        'YYYY-MM',
        'YYYY.MM',
        'YYYY-MM-DD HH:mm',
        'YYYY.MM.DD HH:mm',
        'YYYY/MM/DD HH:mm',
        'YYYY-MM-DD HH:mm:ss',
        'YYYY.MM.DD HH:mm:ss',
        'YYYY/MM/DD HH:mm:ss'
    ];

    defaultFormat() {
        return 'YYYY-MM-DD';
    }

    getFormat(options) {
        return options.format || this.defaultFormat();
    }

    useTimePicker(format) {
        return /[Hhms]/.test(format);
    }

    getPlaceholder(options) {
        return (options.placeholder) ? options.placeholder : this.getFormat(options);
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

        // 달력 아이콘을 붙이려면 input-group으로 감싸야 하는데, 이 래퍼가 끼면서
        // 수평배치(d-flex)일 때 폭이 무너지지 않도록 flex 값을 인라인으로 지정한다.
        // (runtime에서는 styleBuilder()가 주입되지 않으므로 CSS에 기대지 않는다.)
        let $groupEl = $(`<div class="input-group input-group-sm"></div>`);
        $groupEl.css({'flex':'1 1 auto', 'width':'auto'});

        let $inputEl = $(`<input type="text" class="form-control form-control-sm rounded-1" id="${options.id}" >`);
        $inputEl.attr('placeholder'  , this.getPlaceholder(options));
        $inputEl.attr('autocomplete' , 'off');
        $inputEl.attr('data-watch'   , 'true');
        $inputEl.prop('spellcheck'   , false);

        // editable=false는 값 자체를 못 바꾸는 상태(달력도 열리지 않음),
        // directInput=false는 키보드 입력만 막고 달력 선택은 허용하는 상태다.
        if(!options.editable || !options.directInput) {
            $inputEl.prop('readOnly', true);
        }

        $groupEl.append($inputEl);
        $groupEl.append(this.iconElement(options));

        $el.append($groupEl);

        return $el;
    }

    iconElement(options) {
        let $iconEl = $(`
            <div class="input-group-append">
                <span class="input-group-text"><i class="far fa-calendar-alt"></i></span>
            </div>
        `);

        $iconEl.css('cursor', options.editable ? 'pointer' : 'default');
        $iconEl.prop('hidden', !options.useIcon);

        return $iconEl;
    }

/* =======================================
 * Runtime Component Setting
 * ======================================= */
    renderRuntime(options, children) {
        const $el = this.element(options, false);
        const {inputEl} = this.getElement($el);
        super.linkField(inputEl, options, {
            requiredMessage: '날짜를 입력해 주세요.',
            minField: options.minField,
            validate: (value, row) => this.validateDate(inputEl, options, value, row),
            toView: (value) => this.toView(inputEl, options, value),
            defaultValue: () => (options.useToday && options.editable) ? moment().format(this.getFormat(options)) : null
        });

        return $el;
    }

    scriptRuntime(el, options) {
        const {inputEl, iconEl} = this.getElement(el);

        if(!options.editable) {
            return;
        }

        this.createPicker(inputEl, options);

        // readOnly 상태에서는 input 클릭만으로 달력이 열리지 않는 브라우저가 있어
        // 아이콘을 눌러도 열리도록 연결해둔다.
        iconEl.on('click', () => inputEl.trigger('click'));
    }

    // ISO 날짜, 표시 포맷, epoch 밀리초를 읽는다. 빈 값이나 날짜가 아닌 값은 isValid() 가 false 다
    parseDate(options, value) {
        return (typeof value === 'number')
            ? moment(value)
            : moment(String(value ?? ''), [this.getFormat(options), moment.ISO_8601, ...DateInput.FORMATS], true);
    }

    // 날짜 형식과 시작일(minField)과의 앞뒤를 검사해 틀리면 오류 문구를 돌려준다
    validateDate($inputEl, options, value, row) {
        const format = this.getFormat(options);

        // 받은 값은 다른 형식이어도 되므로, 표시 포맷으로 바뀌어 보이는 입력칸의 글자를 검사한다
        if(options.validateFormat && !moment($inputEl.val() || String(value), format, true).isValid()) {
            return `${format} 형식의 날짜를 입력해 주세요.`;
        }

        if(options.minField) {
            const date = this.parseDate(options, value);
            const minDate = this.parseDate(options, row[options.minField]);

            // 화면에 보이는 단위(일, 월, 분)까지만 비교한다
            if(date.isValid() && minDate.isValid()
                && moment(date.format(format), format).isBefore(moment(minDate.format(format), format))) {
                const label = VB.utils.form.fieldLabel($inputEl.closest('.form'), options.minField) || '시작 날짜';
                return `'${label}' 이후 날짜를 입력해 주세요.`;
            }
        }

        return null;
    }

    // 받은 값(ISO 날짜, 다른 표시 포맷, epoch 밀리초)을 표시 포맷으로 바꾸고 달력도 그 날짜로 맞춘다
    toView($inputEl, options, value) {
        const format = this.getFormat(options);
        const date = this.parseDate(options, value);
        const isValid = date.isValid();

        const picker = $inputEl.data('daterangepicker');
        if(picker) {
            picker.setStartDate(isValid ? date : moment());
            picker.setEndDate(isValid ? date : moment());
        }

        return isValid ? date.format(format) : (value ?? '');
    }

    createPicker($inputEl, options) {
        if(!$.fn.daterangepicker) {
            console.error('daterangepicker 플러그인이 로드되지 않아 DateInput의 달력을 사용할 수 없습니다.');
            return;
        }

        const format = this.getFormat(options);
        const useTime = this.useTimePicker(format);

        $inputEl.daterangepicker({
            singleDatePicker : true,
            showDropdowns    : true,
            autoUpdateInput  : false, // 초기 렌더링 시 오늘 날짜가 멋대로 채워지는 것을 막는다.
            timePicker       : useTime,
            timePicker24Hour : /H/.test(format),
            timePickerSeconds: /s/.test(format),
            timePickerIncrement: 1,
            drops            : 'auto',
            locale           : this.locale(format)
        });

        $inputEl.on('apply.daterangepicker', function(e, picker) {
            // input 이벤트가 있어야 연결된 데이터도 바뀐다
            $(this).val(picker.startDate.format(format)).trigger('input').trigger('change');
        });

        $inputEl.on('cancel.daterangepicker', function() {
            $(this).val('').trigger('input').trigger('change');
        });

        if(options.useToday) {
            $inputEl.val(moment().format(format)).trigger('change');
        }
    }

    locale(format) {
        return {
            format      : format,
            applyLabel  : '확인',
            cancelLabel : '취소',
            daysOfWeek  : ['일','월','화','수','목','금','토'],
            monthNames  : ['1월','2월','3월','4월','5월','6월','7월','8월','9월','10월','11월','12월'],
            firstDay    : 0
        };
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
            inputEl:$el.find("input"),
            iconEl:$el.find(".input-group-append"),
            labelEl:$el.children("label")
        }
    }

/* =======================================
 * Option Panel Setting
 * ======================================= */
    optionFormat() {
        return DateInput.FORMATS
                .map(format => `<option value="${format}">${format}</option>`)
                .join('');
    }

    optionPanelView($panel, options) {
        $panel.append(this.optionPanel.sectionTitle('기본'));
        $panel.append(this.optionPanel.input('component-id',{label:'컴포넌트명', size:'col-6', enabled:false}));
        $panel.append(this.optionPanel.input('id',{label:'ID', size:'col-6'}));
        $panel.append(this.optionPanel.input('field',{label:'필드명', size:'col-12', placeholder:'Form 데이터의 컬럼명 (영문)'}));
        $panel.append(this.optionPanel.select('size',{label:'PC 크기', size:'col-6', options:this.optionPanel.optionSize()}));
        $panel.append(this.optionPanel.select('mobileSize',{label:'모바일 크기', size:'col-6', options:this.optionPanel.optionSize()}));
        $panel.append(this.optionPanel.input('width',{label:'width', size:'col-12'}));

        $panel.append(this.optionPanel.sectionTitle('라벨'));
        $panel.append(this.optionPanel.input('label',{label:'라벨', size:'col-6'}));
        $panel.append(this.optionPanel.input('labelWidth',{label:'라벨 width', size:'col-6'}));
        $panel.append(this.optionPanel.toggle('horizontal',{label:'수평배치', size:'col-12'}));

        $panel.append(this.optionPanel.sectionTitle('날짜'));
        $panel.append(this.optionPanel.select('format',{label:'포맷', size:'col-6', options:this.optionFormat()}));
        $panel.append(this.optionPanel.input('placeholder',{label:'placeholder', size:'col-6', placeholder:'미입력시 포맷 표시'}));
        $panel.append(this.optionPanel.toggle('useToday',{label:'오늘 날짜 기본값', size:'col-12'}));
        $panel.append(this.optionPanel.toggle('useIcon',{label:'달력 아이콘 표시', size:'col-12'}));

        $panel.append(this.optionPanel.sectionTitle('동작'));
        $panel.append(this.optionPanel.toggle('editable',{label:'editable', size:'col-12'}));
        $panel.append(this.optionPanel.toggle('directInput',{label:'직접입력 허용', size:'col-12'}));
        $panel.append(this.optionPanel.toggle('hidden',{label:'hidden', size:'col-12'}));

        $panel.append(this.optionPanel.sectionTitle('검증'));
        $panel.append(this.optionPanel.toggle('required',{label:'필수 입력 (필드명 필요)', size:'col-12'}));
        $panel.append(this.optionPanel.toggle('validateFormat',{label:'날짜 형식 검사', size:'col-12'}));
        $panel.append(this.optionPanel.input('minField',{label:'시작일 필드명', size:'col-12', placeholder:'이 필드의 날짜보다 앞설 수 없음'}));
    }

    optionPanelScript($el, options) {
        this.optionPanel.setValue('component-id',this.componentId());
        this.optionPanel.setValue('id',options.id);
        this.optionPanel.setValue('field',options.field);
        this.optionPanel.setValue('size',options.size);
        this.optionPanel.setValue('mobileSize',super.mobileSize(options));
        this.optionPanel.setValue('width',options.width);
        this.optionPanel.setValue('labelWidth',options.labelWidth);
        this.optionPanel.setValue('label',options.label);
        this.optionPanel.setValue('format',this.getFormat(options));
        this.optionPanel.setValue('placeholder',options.placeholder);
        this.optionPanel.check('horizontal',options.horizontal);
        this.optionPanel.check('useToday',options.useToday);
        this.optionPanel.check('useIcon',options.useIcon);
        this.optionPanel.check('editable',options.editable);
        this.optionPanel.check('directInput',options.directInput);
        this.optionPanel.check('hidden',options.hidden);
        this.optionPanel.check('required',!!options.required);
        this.optionPanel.check('validateFormat',!!options.validateFormat);
        this.optionPanel.setValue('minField',options.minField);
    }

    optionPanelEvent($el, options, componentFactory) {
        const {inputEl, iconEl, labelEl} = this.getElement($el);

        const applyReadOnly = () => {
            inputEl.prop('readOnly', !options.editable || !options.directInput);
        };

        this.optionPanel.inputEvent('field',(e) => {
            super.changeOptionValue($el, options, 'field', $(e.target).val().trim());
        });

        this.optionPanel.inputEvent('id',(e) => {
            super.changeOptionValue($el, options, 'id', $(e.target).val());
            inputEl.attr('id', options.id);
            labelEl.attr('for', options.id);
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

        this.optionPanel.changeEvent('format',(e) => {
            super.changeOptionValue($el, options, 'format', $(e.target).val());
            inputEl.attr('placeholder', this.getPlaceholder(options));
        });

        this.optionPanel.inputEvent('placeholder',(e) => {
            super.changeOptionValue($el, options, 'placeholder', $(e.target).val());
            inputEl.attr('placeholder', this.getPlaceholder(options));
        });

        this.optionPanel.changeEvent('useToday',(e) => {
            super.changeOptionValue($el, options, 'useToday', $(e.target).is(':checked'));
        });

        this.optionPanel.changeEvent('useIcon',(e) => {
            let value = $(e.target).is(':checked');

            super.changeOptionValue($el, options, 'useIcon', value);
            iconEl.prop('hidden', !value);
        });

        this.optionPanel.changeEvent('required',(e) => {
            super.changeOptionValue($el, options, 'required', $(e.target).is(':checked'));
            super.markRequired($el, options);
        });

        this.optionPanel.changeEvent('validateFormat',(e) => {
            super.changeOptionValue($el, options, 'validateFormat', $(e.target).is(':checked'));
        });

        this.optionPanel.inputEvent('minField',(e) => {
            super.changeOptionValue($el, options, 'minField', $(e.target).val().trim());
        });

        this.optionPanel.changeEvent('hidden',(e) => {
            let value = $(e.target).is(':checked');

            super.changeOptionValue($el, options, 'hidden', value);
            $el.prop('hidden', value);
        });

        this.optionPanel.changeEvent('editable',(e) => {
            let value = $(e.target).is(':checked');

            super.changeOptionValue($el, options, 'editable', value);
            iconEl.css('cursor', value ? 'pointer' : 'default');
            applyReadOnly();
        });

        this.optionPanel.changeEvent('directInput',(e) => {
            super.changeOptionValue($el, options, 'directInput', $(e.target).is(':checked'));
            applyReadOnly();
        });
    }
}
