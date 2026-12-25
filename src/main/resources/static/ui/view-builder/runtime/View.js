class View {
    constructor(
        canvasId,
        globalVariable,
        actionExecutor,
        actionsFactory,
        componentFactory,
        utils
        ) {
        this.canvasId = canvasId;
        this.globalVariable = globalVariable;
        this.actionExecutor = actionExecutor;
        this.actionsFactory = actionsFactory;
        this.componentFactory = componentFactory;
        this.utils = utils;
    }

    init(objectCode, viewData) {
        const self = this;

        // MCP 화면 미리보기(/mcp/preview/{token})는 초안 정의를 미리보기 주소에서 받는다
        const definitionUrl = (window.VB_PREVIEW && window.VB_PREVIEW.definitionUrl)
            ? window.VB_PREVIEW.definitionUrl
            : `/${APPLICATION_ID}/pages/${objectCode}/definition`;

        this.utils.httpClient.get(definitionUrl,{},
            function(response){
                let view;
                if(viewData) {
                    view = viewData;
                }
                else {
                    try {
                        view = JSON.parse(response.viewObjectContent.content);
                    }
                    catch(e) {
                        console.error("JSON 파싱 실패:", e.message)
                        alert("화면을 파싱하는데 실패하였습니다.");
                        return;
                    }
                }

                self.globalVariable.init();
                self.actionExecutor.init();

                self.globalVariable.setCode(response.codeMap);

                const render = new Render(self.actionsFactory, self.componentFactory);
                render.init(self.canvasId, response.viewObject, view, response.viewActions);
            },
            function(error){
                alert("화면을 불러오는데 실패하였습니다.");
            }
        );
    }
}