class ActionExecutor {
    init() {
        window.VB.doAction = this.createDoAction();
    }

    // 액션이 돌려준 값을 그대로 돌려준다. WORKFLOW 액션은 끝나면 완료되는 Promise(성공 true, 실패 false)다
    createDoAction() {
        const code = `
            return window.VB.actions[actionName](...args);
        `;

        return new Function("actionName", "...args", code);
    }
}