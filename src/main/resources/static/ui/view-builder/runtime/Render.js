class Render {
    constructor(actionsFactory, componentFactory) {
        this.initQueue = [];
        this.actionsFactory = actionsFactory;
        this.componentFactory = componentFactory;
    }

    init(id, viewObject, viewData, actionsData) {
        this.initQueue = [];

        this.registerActions(actionsData);

        this.render(id, viewObject, viewData);

        for (let initQ of this.initQueue) {
            initQ();
        }

        this.runInitActions(actionsData);
    }

    /**
     * 초기 실행 순서(initOrder)가 있는 액션을 작은 번호부터 실행한다. 같은 번호는 함께 실행하고, 모두 끝나야 다음 번호로 간다.
     * 하나라도 실패하면(워크플로우 실패, 스크립트 오류, 확인창 취소, return false) 다음 번호는 실행하지 않는다.
     */
    async runInitActions(actionsData) {
        const targets = (actionsData || []).filter(action => action.actionName && action.initOrder != null);
        const orders = [...new Set(targets.map(action => Number(action.initOrder)))].sort((a, b) => a - b);

        for(const order of orders) {
            const names = targets.filter(action => Number(action.initOrder) === order).map(action => action.actionName);
            const results = await Promise.all(names.map(name => this.runInitAction(name)));

            if(results.includes(false)) {
                console.warn(`초기 실행 ${order}번 액션이 실패해 다음 액션을 실행하지 않습니다.`, names.filter((name, i) => !results[i]));
                return;
            }
        }
    }

    async runInitAction(actionName) {
        try {
            return (await VB.doAction(actionName)) !== false;
        }
        catch(e) {
            console.error(`초기 실행 액션 오류: ${actionName}`, e);
            return false;
        }
    }

    registerActions(data) {
        if(!data) {
            return;
        }

        for(const actionData of data) {
            const action = this.actionsFactory.instance(actionData.type);

            action.register(actionData);
        }
    }

    render(id, viewObject, data) {
        // Toolbar Rendering
        if(viewObject.useToolbar) {
            $(".toolbar-section").append(this.toolbar());
        }

        // View Object Content Rendering
        const contentWrapper = $('<div>')
            .addClass('wrapper')
            .attr('id', id);

        contentWrapper.append(this.component(data));

        $(".content-section").append(contentWrapper);
    }

    component(viewData) {
        if (!viewData) {
            return $();
        }

        const frag = $(document.createDocumentFragment());

        for (let data of viewData) {
            const componentEl = this.componentFactory.instance(data.type);

            let children = null;
            if(data.children) {
                children = this.getChildren(children, data);
            }

            if(componentEl != null) {
                const viewObject = componentEl.render(this.initQueue, data, children);
                frag.append(viewObject);
            }
        }

        return frag;
    }

    getChildren(children, data) {
        if(data.type == 'card') {
            const header = [];
            const body = [];

            for (const child of data.children ?? []) {
                if (child.type === 'card-body') body.push(child);
                else header.push(child);
            }

            return {
                  cardHeader: this.component(header),
                  cardChildren: this.component(body)
              }
        }
        else {
            return this.component(data.children);
        }
    }

    toolbar() {
        return $(`
            <nav class="navbar navbar-expand  navbar-light toolbar">
                <ul class="navbar-nav ml-auto">
                    <li class="nav-item">
                        <a class="nav-link" href="#" role="button" data-toggle="tooltip" title="즐겨찾기" onClick="">
                            <i class="far fa-star"></i>
                        </a>
                    </li>
                    <li class="nav-item">
                        <a class="nav-link" href="#" role="button" data-toggle="tooltip" title="가이드" onClick="">
                            <i class="fas fa-info"></i>
                        </a>
                    </li>
                    <li class="nav-item">
                        <a class="nav-link" href="#" role="button" data-toggle="tooltip" title="공유하기" onClick="VB.utils.toolbar.share()">
                            <i class="fas fa-share-alt"></i>
                        </a>
                    </li>
                    <li class="nav-item">
                        <a class="nav-link" href="#" role="button" data-toggle="tooltip" title="새로고침" onClick="VB.utils.toolbar.refresh()">
                            <i class="fas fa-redo-alt"></i>
                        </a>
                    </li>
                </ul>
            </nav>
        `);
    }
}