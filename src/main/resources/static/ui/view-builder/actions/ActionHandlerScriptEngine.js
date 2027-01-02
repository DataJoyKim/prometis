class ActionHandlerScriptEngine  {
    constructor() {
        this.HANDLER_TYPE = [
            {code:'ACTION', name:'액션'},
            {code:'DATA_BINDING', name:'데이터바인딩'},
            {code:'TOAST', name:'토스트'},
            {code:'ALERT', name:'얼럿'},
        ];
        this.TOAST_TYPE = ['success', 'info', 'warning', 'error'];
    }

    // 사용자가 적은 글을 액션 코드에 넣을 문자열 리터럴로 바꾼다.
    // 옵션 칸은 한 줄이라 줄바꿈을 \n 으로 적는다. 따옴표를 피하려고 \' 로 적어 둔 예전 문구도 그대로 읽는다
    toLiteral(text) {
        const value = String(text ?? '').replace(/\\([n'"\\])/g, (match, char) => char === 'n' ? '\n' : char);
        return JSON.stringify(value);
    }

    // defaultToastType: 토스트에 type 을 적지 않았을 때의 모양 (결과 처리 success, 실패 처리 error)
    createScript(resultHandler, defaultToastType = 'success') {
        let code = '';

        // 처리를 적지 않은 액션도 있다 (DSL 로 만든 화면). 하나 때문에 화면 전체가 멈추지 않게 한다
        const handlers = Array.isArray(resultHandler) ? [...resultHandler] : [];
        handlers.sort((a, b) => Number(a.orderNum) - Number(b.orderNum));

        for(const handler of handlers) {
            const content = (handler.handlerContent) ? JSON.parse(handler.handlerContent) : null;

            if(handler.handlerType === 'ALERT') {
                code += `alert(${this.toLiteral(content?.message)} || _message);`;
            }
            else if(handler.handlerType === 'TOAST') {
                const type = this.TOAST_TYPE.includes(content?.type) ? content.type : defaultToastType;

                if(content?.message) {
                    code += `App.toast.show('${type}', ${this.toLiteral(content.message)});`;
                }
                else if(defaultToastType === 'error') {
                    code += `App.toast.show('${type}', '처리하지 못했습니다', _message);`;
                }
                else {
                    code += `App.toast.show('${type}', _message || '처리했습니다');`;
                }
            }
            else if(handler.handlerType === 'ACTION') {
                const actionName = content.actionName;
                const args = '_data';
                // 이어서 부른 액션까지 끝난 뒤에 끝난 것으로 보도록 결과를 모은다 (Workflow.js)
                code += `_actionResults.push(VB.doAction('${actionName}', ${args}));`;
            }
            else if(handler.handlerType === 'DATA_BINDING') {
                const messageId = content.messageId;
                const dataProvider = (content.dataProvider) ? content.dataProvider : content.messageId;
                const dataVariable = '_data';
                code += `$('div[dataProvider="${dataProvider}"]').trigger('bindData',[${dataVariable}['${messageId}']]); `;
            }
        }

        return code;
    }

    createOptionSheet(optionPanel, id, width, height) {
        return optionPanel.sheetScript(id, width, height,
            [
                {field:'orderNum', label:'순서', type:'text', width:80, hide:false, editable: true, align:'center', required:false},
                {field:'handlerType', label:'유형', type:'combo', width:130, hide:false, editable: true, align:'center', required:false, comboCodes:this.HANDLER_TYPE},
                {field:'handlerContent', label:'내용', type:'text', width:300, hide:false, editable: true, align:'left', required:false}
            ]);
    }
}