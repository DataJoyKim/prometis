/**
 * 줄 단위 비교 표 (콘솔 Deploy, 화면빌더 AI Chat). 표의 모양(dp-add / dp-del / dp-ln / dp-sign / dp-fold)은 쓰는 화면이 정한다.
 *
 *   App.diffView.render('#viewer', before, after);   // before / after 가 null 이면 없는 파일
 *   App.diffView.plain('#viewer', content);          // 비교 없이 줄 번호만
 */
(function(window, $) {
    // 같은 줄이 이보다 길게 이어지면 접어서 보여준다
    const DIFF_CONTEXT = 3;
    // 한 줄이 너무 길면(이미지 base64 등) 자른다
    const MAX_LINE_LENGTH = 400;

    function escapeHtml(text) {
        return $('<div>').text(text).html();
    }

    function lineHtml(text) {
        if(text.length <= MAX_LINE_LENGTH) return escapeHtml(text);
        return escapeHtml(text.substring(0, MAX_LINE_LENGTH)) + `<span class="dp-cut"> … (${text.length.toLocaleString()}자 중 일부)</span>`;
    }

    function splitLines(text) {
        if(text == null) return [];
        const lines = text.split('\n');
        if(lines.length && lines[lines.length - 1] === '') lines.pop();
        return lines;
    }

    function renderPlain(viewerSelector, content) {
        const rows = splitLines(content).map((line, index) =>
            `<tr><td class="dp-ln">${index + 1}</td><td>${lineHtml(line)}</td></tr>`);
        $(viewerSelector).html(`<table>${rows.join('')}</table>`);
    }

    /**
     * before -> after 줄 단위 비교 (LCS). 같은 줄이 길게 이어지는 구간은 앞뒤 DIFF_CONTEXT 줄만 남기고 접는다.
     */
    function renderDiff(viewerSelector, before, after) {
        const ops = diffLines(splitLines(before), splitLines(after));

        const rows = [];
        let i = 0;
        while(i < ops.length) {
            if(ops[i].type !== 'same') {
                rows.push(diffRow(ops[i]));
                i++;
                continue;
            }

            let end = i;
            while(end < ops.length && ops[end].type === 'same') end++;

            const run = end - i;
            const keepHead = i === 0 ? 0 : DIFF_CONTEXT;
            const keepTail = end === ops.length ? 0 : DIFF_CONTEXT;

            if(run > keepHead + keepTail + 1) {
                for(let k = i; k < i + keepHead; k++) rows.push(diffRow(ops[k]));
                rows.push(`<tr class="dp-fold"><td colspan="4">⋯ 같은 내용 ${run - keepHead - keepTail}줄 ⋯</td></tr>`);
                for(let k = end - keepTail; k < end; k++) rows.push(diffRow(ops[k]));
            }
            else {
                for(let k = i; k < end; k++) rows.push(diffRow(ops[k]));
            }
            i = end;
        }

        $(viewerSelector).html(`<table>${rows.join('')}</table>`);
    }

    function diffRow(op) {
        const cls = op.type === 'add' ? 'dp-add' : (op.type === 'del' ? 'dp-del' : '');
        const sign = op.type === 'add' ? '+' : (op.type === 'del' ? '-' : ' ');
        return `<tr class="${cls}"><td class="dp-ln">${op.oldNo || ''}</td><td class="dp-ln">${op.newNo || ''}</td><td class="dp-sign">${sign}</td><td>${lineHtml(op.text)}</td></tr>`;
    }

    function diffLines(a, b) {
        // 앞뒤의 같은 줄은 표를 만들기 전에 떼어낸다
        let start = 0;
        while(start < a.length && start < b.length && a[start] === b[start]) start++;
        let endA = a.length, endB = b.length;
        while(endA > start && endB > start && a[endA - 1] === b[endB - 1]) { endA--; endB--; }

        const ops = [];
        for(let k = 0; k < start; k++) ops.push({ type: 'same', text: a[k], oldNo: k + 1, newNo: k + 1 });

        const midA = a.slice(start, endA), midB = b.slice(start, endB);
        const n = midA.length, m = midB.length;

        if(n * m > 4000000) {
            // 너무 크면 줄 맞춤 없이 지운 줄, 추가한 줄 순서로 보여준다
            midA.forEach((text, k) => ops.push({ type: 'del', text: text, oldNo: start + k + 1 }));
            midB.forEach((text, k) => ops.push({ type: 'add', text: text, newNo: start + k + 1 }));
        }
        else {
            const width = m + 1;
            const lcs = new Uint32Array((n + 1) * width);
            for(let x = n - 1; x >= 0; x--) {
                for(let y = m - 1; y >= 0; y--) {
                    lcs[x * width + y] = midA[x] === midB[y]
                        ? lcs[(x + 1) * width + y + 1] + 1
                        : Math.max(lcs[(x + 1) * width + y], lcs[x * width + y + 1]);
                }
            }

            let x = 0, y = 0;
            while(x < n || y < m) {
                if(x < n && y < m && midA[x] === midB[y]) {
                    ops.push({ type: 'same', text: midA[x], oldNo: start + x + 1, newNo: start + y + 1 });
                    x++; y++;
                }
                else if(y < m && (x >= n || lcs[x * width + y + 1] >= lcs[(x + 1) * width + y])) {
                    ops.push({ type: 'add', text: midB[y], newNo: start + y + 1 });
                    y++;
                }
                else {
                    ops.push({ type: 'del', text: midA[x], oldNo: start + x + 1 });
                    x++;
                }
            }
        }

        for(let k = 0; k < a.length - endA; k++) {
            ops.push({ type: 'same', text: a[endA + k], oldNo: endA + k + 1, newNo: endB + k + 1 });
        }
        return ops;
    }

    window.App = window.App || {};
    window.App.diffView = {render: renderDiff, plain: renderPlain};
})(window, jQuery);
