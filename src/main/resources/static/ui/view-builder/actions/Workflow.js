class Workflow extends Actions {
    constructor(optionPanel, globalVariable) {
        super(optionPanel, globalVariable);
        this.globalVariable = globalVariable;
    }

    actionOptions() {
        return [
            {id:'workflowCode', label:'워크플로우ID', type:'text', size:'col-6', defaultValue:''},
            {id:'confirmMsg', label:'확인창 메시지', type:'text', size:'col-6', defaultValue:''},
            {id:'confirmText', label:'확인 버튼 문구', type:'text', size:'col-6', defaultValue:''},
            {id:'confirmType', label:'확인창 모양', type:'select', size:'col-6', defaultValue:'', options:[
                {value:'', name:'자동 (삭제 같은 말이 있으면 위험)'},
                {value:'default', name:'일반'},
                {value:'danger', name:'위험 (빨간 버튼)'}
            ]},
            {id:'skipValidation', label:'입력값 검증', type:'select', size:'col-6', defaultValue:'', options:[
                {value:'', name:'함'},
                {value:'Y', name:'안 함 (임시저장 등)'}
            ]},
            {id:'requestMessages', label:'요청메시지 설정', type:'sheet', size:'col-12', defaultValue:''},
            {id:'resultHandler', label:'결과 처리', type:'sheet', size:'col-12', defaultValue:''},
            {id:'failureHandler', label:'실패 처리', type:'sheet', size:'col-12', defaultValue:''}
        ]
    }

    register(data) {
        const name = data.actionName;
        const argsName = data.argsName;
        const options = JSON.parse(data.contents);

        if (!name) {
            return;
        }

        const workflowCode = options.workflowCode;
        const requestMessages = options.requestMessages || [];
        const resultHandler = options.resultHandler;
        const failureHandler = options.failureHandler;

        let message = `global.${this.globalVariable.variable.message}`;
        const requestMessagesSetting = JSON.stringify(requestMessages);

        // 함수 코드 생성
        let code = ``;

        // 요청메시지 코드 생성
        code += `
            let requestMessage = {};

            const requestMessagesSetting = ${requestMessagesSetting};

            // 삭제(_status D)로 보내는 메시지는 입력값을 검증하지 않는다
            const _skipValidation = (setting) => ${options.skipValidation === 'Y'}
                || (!!setting.columnSet && JSON.parse(setting.columnSet)._status === 'D');

            if(!VB.utils.form.validate([...requestMessagesSetting].filter(setting => !_skipValidation(setting)).map(setting => setting.messageId))) {
                return false;
            }

            for(const setting of requestMessagesSetting) {                
                const dataProvider = $("div[dataProvider='"+setting.messageId+"']");
                if(dataProvider[0]) {
                    try {
                        requestMessage[setting.messageId] = $("div[dataProvider='"+setting.messageId+"']").triggerHandler('getData', [{skipValidation: _skipValidation(setting)}]);
                    } catch (e) {
                        App.toast.warning(e.message);
                        return false;
                    }
                }
                else {
                    const messageData = ${message}[setting.messageId];
                    requestMessage[setting.messageId] = ((messageData) ? messageData : [{}]);
                }
                
                if(setting.columnSet) {
                    const columnSet = JSON.parse(setting.columnSet);
                    // 컬럼 설정은 요청에만 넣는다. 복사하지 않으면 화면의 데이터에도 남는다 (삭제를 취소해도 _status 가 D 로 남는 등)
                    const messageData = requestMessage[setting.messageId].map(row => ({...row}));
                    requestMessage[setting.messageId] = messageData;
                    for(let messageDataObj of messageData) {
                        for(const col in columnSet) {
                            messageDataObj[col] = columnSet[col];
                        }
                    }
                }
            }
        `;

        // 워크플로우 실행 코드 생성
        // 결과/실패 처리와 거기서 이어 부른 액션까지 끝나면 완료되는 Promise 를 돌려준다 (성공 true, 실패 false)
        code += `
            const _execute = function() {
            return new Promise(function(_resolve) {
            VB.utils.workflowClient.execute('${workflowCode}',requestMessage,
        `;

        // 결과 코드 생성
        code += `function(response){ const _actionResults = []; try {`;

        // 결과 처리기 사용하기위한 변수 선언.
        code += `   const _data = response.contents;`;
        code += `   const _message = response.message;`;
        code += VB.actionHandlerScriptEngine.createScript(resultHandler, 'success');

        code += `
            _resolve(Promise.all(_actionResults).then(function(results) { return !results.includes(false); }));
            } catch(e) { _resolve(false); throw e; }
        },`;

        // 실패 코드 생성
        code += `function(code, status, message){ const _actionResults = []; try {`;

        // 실패 처리기 사용하기위한 변수 선언.
        code += `   const _data = {code:code,status:status,message:message};`;
        code += `   const _message = '['+code+'] ' + message;`;
        code += VB.actionHandlerScriptEngine.createScript(failureHandler, 'error');

        code += `
            _resolve(Promise.all(_actionResults).then(function() { return false; }));
            } catch(e) { _resolve(false); throw e; }
        }`;

        // 워크플로우 end
        code += `
            );
            });
            };
        `;

        // 확인창이 있으면 확인했을 때만 실행한다. 취소하면 false 로 끝난다
        if(options.confirmMsg) {
            code += `return App.confirm(${this.confirmOption(options)}).then(function(ok) { return ok ? _execute() : false; });`;
        }
        else {
            code += `return _execute();`;
        }

        super.registerAction(name,argsName,code);
    }

    // App.confirm 에 넘길 옵션 코드. 적지 않은 것은 넘기지 않아 Confirm.js 가 문구를 보고 정한다
    confirmOption(options) {
        const engine = VB.actionHandlerScriptEngine;
        const props = [`message: ${engine.toLiteral(options.confirmMsg)}`];

        if(options.confirmText) {
            props.push(`confirmText: ${engine.toLiteral(options.confirmText)}`);
        }
        if(options.confirmType === 'danger' || options.confirmType === 'default') {
            props.push(`danger: ${options.confirmType === 'danger'}`);
        }

        return `{${props.join(', ')}}`;
    }

    optionPanelView($panel, optionPanel) {
        $panel.append(optionPanel.sectionTitle('기본'));
        $panel.append(optionPanel.getHtml('workflowCode'));
        $panel.append(optionPanel.getHtml('confirmMsg'));
        $panel.append(optionPanel.getHtml('confirmText'));
        $panel.append(optionPanel.getHtml('confirmType'));
        $panel.append(optionPanel.getHtml('skipValidation'));

        $panel.append(optionPanel.sectionTitle('요청 메시지'));
        $panel.append(optionPanel.getHtml('requestMessages'));

        optionPanel.sheetScript('requestMessages', "100%", "200px",
            [
               {field:'messageId', label:'메시지ID', type:'text', width:180, hide:false, editable: true, align:'left', required:false},
                {field:'columnSet', label:'컬럼 설정', type:'text', width:350, hide:false, editable: true, align:'left', required:false}
           ]);

        $panel.append(optionPanel.sectionTitle('결과 처리'));
        $panel.append(optionPanel.getHtml('resultHandler'));
        VB.actionHandlerScriptEngine.createOptionSheet(optionPanel, 'resultHandler', "100%", "250px");

        $panel.append(optionPanel.sectionTitle('실패 처리'));
        $panel.append(optionPanel.getHtml('failureHandler'));
        VB.actionHandlerScriptEngine.createOptionSheet(optionPanel, 'failureHandler', "100%", "250px");
    }
}