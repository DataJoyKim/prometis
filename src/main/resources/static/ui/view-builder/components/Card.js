class Card extends ViewObject {
    constructor(optionPanel) {
        super(optionPanel);
        this.optionPanel = optionPanel;
    }

    componentId() {
        return 'card';
    }

    componentOptions() {
        return {
           id:this.componentId() + super.getComponentIdNumber(),
           size:"col-12",
           mobileSize:"col-12",
           title:"Title",
           icon:"",
           description:"",
           useCardHeader:true,
           useHeaderDivider:true
       };
    }

    // 헤더 구분선은 기본으로 보이고, 끈 카드만 없앤다 (옵션이 없는 예전 카드도 보인다)
    dividerClass(options) {
        return options.useHeaderDivider === false ? '' : 'ui-card-divided';
    }

/* =======================================
 * Runtime Component Setting
 * ======================================= */
    renderRuntime(options, children) {
        let carHeaderHtml = ``;
        if(options.useCardHeader) {
            carHeaderHtml = `
               <div class="card-header">
                    <div class="ui-card-heading">
                        <h3 class="card-title"><i class="ui-card-icon"></i><span class="ui-card-title-text">${options.title}</span></h3>
                        <p class="ui-card-desc"></p>
                    </div>
                    <div class="card-tools">
                    </div>
               </div>
            `;
        }

        let el = $(`
            <div class="${super.responsiveSize(options)}">
                 <div id="${options.id}" class="card ui-card ${this.dividerClass(options)}">
                     ${carHeaderHtml}
                 </div>
            </div>
        `);

        const cardEl = el.children(".card");
        cardEl.find(".ui-card-icon").addClass(options.icon || '');
        cardEl.find(".ui-card-desc").text(options.description || '');

        if (children && children.cardHeader) {
            cardEl.children(".card-header").children(".card-tools").append(children.cardHeader);
        }

        if (children && children.cardChildren) {
            cardEl.append(children.cardChildren);
        }

        return el;
    }

    scriptRuntime(el, options) {}

/* =======================================
 * Builder Component Setting
 * ======================================= */
    renderBuilder(options) {
        let cardHeaderClass = ``;
        if(!options.useCardHeader) {
            cardHeaderClass = `d-none`;
        }

        let el = `
            <div id="${options.id}" class="component ${options.size} vb-item" data-type="${this.componentId()}">
                ${super.componentDeleteBtn()}
                 <div class="card ui-card ${this.dividerClass(options)}">
                    <div class="card-header ${cardHeaderClass}">
                        <div class="ui-card-heading">
                            <h3 class="card-title"><i class="ui-card-icon"></i><span class="ui-card-title-text">${options.title}</span></h3>
                            <p class="ui-card-desc"></p>
                        </div>
                        <div class="card-tools vb-container">
                        </div>
                    </div>
                 </div>
            </div>
        `;

        const $el = $(el);
        const {cardIconEl, cardDescEl} = this.getElement($el);
        cardIconEl.addClass(options.icon || '');
        cardDescEl.text(options.description || '');

        return $el;
    }

    styleBuilder() {
        return `
            .vb-item[data-type="${this.componentId()}"] .card-tools {
                padding: 3px 3px 3px 32px;
                min-height: 40px;
                border: 1px dashed transparent;
                border-radius: 10px;
                transition: border-color .12s ease, background-color .12s ease;
            }
            /* 버튼 영역 점선은 비어 있거나 카드를 가리키거나 선택했을 때만 보인다 */
            .vb-item[data-type="${this.componentId()}"] .card-tools:not(:has(> *)) {
                min-width: 150px;
                border-color: #cacaca;
                background-color: #fafafa;
            }
            .vb-item[data-type="${this.componentId()}"]:hover > .card > .card-header > .card-tools,
            .vb-item[data-type="${this.componentId()}"].selected > .card > .card-header > .card-tools {
                border-color: #cacaca;
            }
            .vb-item[data-type="${this.componentId()}"] .card-tools:hover {
                background-color: #f4f4f4;
            }
        `;
    }

    componentContainerConfig($componentEl) {
        // 예전 코드는 body 영역(card-body가 실제로 들어가는 곳)이 아니라 카드 바깥쪽
        // 래퍼($componentEl)에 정렬을 걸고 있어서 card-body 재정렬이 의도대로
        // 동작하지 않았다. 실제로 card-body가 append되는 .card 엘리먼트를 대상으로 한다.
        const {cardEl, cardToolsEl} = this.getElement($componentEl);

        return [
            {
                element: cardToolsEl,
                allowedComponentIds: ["button","custom-html"]
            },
            {
                element: cardEl,
                allowedComponentIds: ["card-body"]
            }
        ];
    }

    // Card는 헤더 버튼/컨텐츠 영역 추가를 전용 버튼으로 이미 제공하고, 헤더를 끄면 헤더 영역
    // (card-tools)이 숨겨져 거기 넣은 컴포넌트가 안 보이므로 공통 "컴포넌트 추가"는 붙이지 않는다.
    addableChildComponents($el) {
        return {};
    }

    afterAddComponent(componentFactory, $el, $componentEl) {
        super.addComponentByType(componentFactory, 'card-body', this.getElement($componentEl).cardEl);
    }

    getElement($el) {
        const cardEl = $el.children(".card");
        const cardHeaderEl = cardEl.children(".card-header");

        return {
            cardEl:cardEl,
            cardHeaderEl:cardHeaderEl,
            cardIconEl:cardHeaderEl.find("> .ui-card-heading > .card-title > .ui-card-icon"),
            cardTitleEl:cardHeaderEl.find("> .ui-card-heading > .card-title > .ui-card-title-text"),
            cardDescEl:cardHeaderEl.find("> .ui-card-heading > .ui-card-desc"),
            cardToolsEl:cardHeaderEl.children(".card-tools")
        }
    }

/* =======================================
 * Option Panel Setting
 * ======================================= */
    optionPanelView($panel, options) {
        $panel.append(this.optionPanel.sectionTitle('기본'));
        $panel.append(this.optionPanel.input('component-id',{label:'컴포넌트명', size:'col-6', enabled:false}));
        $panel.append(this.optionPanel.input('id',{label:'ID', size:'col-6'}));
        $panel.append(this.optionPanel.select('size',{label:'PC 크기', size:'col-6', options:this.optionPanel.optionSize()}));
        $panel.append(this.optionPanel.select('mobileSize',{label:'모바일 크기', size:'col-6', options:this.optionPanel.optionSize()}));

        $panel.append(this.optionPanel.sectionTitle('헤더'));
        $panel.append(this.optionPanel.toggle('header-use',{label:'Card Header 사용', size:'col-12'}));
        $panel.append(this.optionPanel.toggle('header-divider',{label:'헤더 구분선', size:'col-12'}));
        $panel.append(this.optionPanel.iconInput('icon',{label:'Card Header 아이콘', size:'col-12', placeholder:'fas fa-building'}));
        $panel.append(this.optionPanel.input('title-input',{label:'Card Header 제목', size:'col-12'}));
        $panel.append(this.optionPanel.input('description-input',{label:'Card Header 설명', size:'col-12', placeholder:'제목 아래에 작게 보입니다 (선택)'}));
        $panel.append(this.optionPanel.button('button-add',{label:'헤더 버튼 추가', size:'col-12', btnLabel:'추가',icon:'fas fa-plus'}));

        $panel.append(this.optionPanel.sectionTitle('내용'));
        $panel.append(this.optionPanel.button('body-add',{label:'컨텐츠 영역 추가', size:'col-12', btnLabel:'추가',icon:'fas fa-plus'}));
    }

    optionPanelScript($el, options) {
        this.optionPanel.setValue('component-id',this.componentId());
        this.optionPanel.setValue('id',options.id);
        this.optionPanel.setIconValue('icon',options.icon);
        this.optionPanel.setValue('title-input',options.title);
        this.optionPanel.setValue('description-input',options.description);
        this.optionPanel.setValue('size',options.size);
        this.optionPanel.setValue('mobileSize',super.mobileSize(options));
        this.optionPanel.check('header-use',options.useCardHeader);
        this.optionPanel.check('header-divider',options.useHeaderDivider !== false);
    }

    optionPanelEvent($el, options, componentFactory) {
        const {cardEl, cardHeaderEl, cardIconEl, cardTitleEl, cardDescEl, cardToolsEl} = this.getElement($el);

        this.optionPanel.inputEvent('id',(e) => {
            super.changeOptionValue($el, options, 'id', $(e.target).val());
        });

        this.optionPanel.changeEvent('size',(e) => {
            super.changeOptionValue($el, options, 'size', $(e.target).val());
            super.changeSize($el, options.size);
            this.optionPanel.setValue('mobileSize',super.mobileSize(options));
        });

        // 빌더 캔버스는 PC 크기로 보여주므로 모바일 크기는 값만 바꾼다
        this.optionPanel.changeEvent('mobileSize',(e) => {
            super.changeOptionValue($el, options, 'mobileSize', $(e.target).val());
        });

        this.optionPanel.inputEvent('icon',(e) => {
            cardIconEl.removeClass(options.icon || '');
            super.changeOptionValue($el, options, 'icon', $(e.target).val().trim());
            cardIconEl.addClass(options.icon);
        });

        this.optionPanel.inputEvent('title-input',(e) => {
            super.changeOptionValue($el, options, 'title', $(e.target).val());
            cardTitleEl.text(options.title);
        });

        this.optionPanel.inputEvent('description-input',(e) => {
            super.changeOptionValue($el, options, 'description', $(e.target).val());
            cardDescEl.text(options.description);
        });

        this.optionPanel.clickEvent('button-add',(e) => {
            super.addComponentByType(componentFactory, 'button', cardToolsEl);
        });

        this.optionPanel.clickEvent('body-add',(e) => {
            super.addComponentByType(componentFactory, 'card-body', cardEl);
        });

        this.optionPanel.clickEvent('header-divider',(e) => {
            super.changeOptionValue($el, options, 'useHeaderDivider', $(e.target).is(':checked'));
            cardEl.toggleClass('ui-card-divided', options.useHeaderDivider);
        });

        this.optionPanel.clickEvent('header-use',(e) => {
            cardHeaderEl.removeClass('d-none');

            let value = $(e.target).is(':checked');
            super.changeOptionValue($el, options, 'useCardHeader', value);

            if(!value) {
                cardHeaderEl.addClass('d-none');
            }
        });
    }
}