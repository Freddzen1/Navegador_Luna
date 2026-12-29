// Widens the selection to its whole sentence or paragraph, across links, bold text and the like.
// Returns where a tap can bring its handles back, away from anything that a tap would open: "x,y", from 0 to 1.
const wholeParagraph = __PARAGRAPH__;
const selection = window.getSelection();
if (selection.rangeCount === 0) return false;
const range = selection.getRangeAt(0);

const inline = e => /^(inline|ruby|contents)/.test(getComputedStyle(e).display);
const blockOf = node => {
    let e = node.nodeType === Node.ELEMENT_NODE ? node : node.parentElement;
    while (e.parentElement && inline(e)) e = e.parentElement;
    return e;
};

// The text of a block and where each of its nodes starts in it. Other blocks inside count as a line break.
const read = block => {
    const walker = document.createTreeWalker(block, NodeFilter.SHOW_TEXT | NodeFilter.SHOW_ELEMENT);
    const parts = [];
    let text = "";
    while (walker.nextNode()) {
        const node = walker.currentNode;
        if (node.nodeType === Node.ELEMENT_NODE) {
            if (node.tagName === "BR" || (!inline(node) && getComputedStyle(node).display !== "none")) text += "\n";
        } else if (node.data && blockOf(node) === block) {
            parts.push({ node: node, at: text.length });
            const keepsBreaks = /^(pre|break)/.test(getComputedStyle(node.parentElement).whiteSpace);
            text += keepsBreaks ? node.data : node.data.replace(/\s/g, " ");
        }
    }
    return { text: text, parts: parts };
};

const indexOf = (block, node, offset) => {
    const own = block.parts.find(p => p.node === node);
    if (own) return own.at + offset;
    const point = document.createRange();
    point.setStart(node, offset);
    const next = block.parts.find(p => point.comparePoint(p.node, 0) >= 0);
    return next ? next.at : block.text.length;
};

const stretchOf = (text, index) => {
    if (wholeParagraph) {
        const end = text.indexOf("\n", index);
        return [text.lastIndexOf("\n", index - 1) + 1, end < 0 ? text.length : end];
    }
    const sentences = /[^\n]*?(?:[.?!\u2026]+(?:["'\u00bb\u201d\u2019)\]]|\[[^\]\n]{1,12}\])*(?=\s|$)|[\u3002\uff1f\uff01]+)|[^\n]+/g;
    for (const m of text.matchAll(sentences)) {
        if (index < m.index + m[0].length) return [Math.min(m.index, index), m.index + m[0].length];
    }
    return [index, text.length];
};

const first = read(blockOf(range.startContainer));
const last = read(blockOf(range.endContainer));
let start = indexOf(first, range.startContainer, range.startOffset);
let end = indexOf(last, range.endContainer, range.endOffset);
while (start < first.text.length && /\s/.test(first.text[start])) start++;
while (end > 0 && /\s/.test(last.text[end - 1])) end--;
start = stretchOf(first.text, start)[0];
end = stretchOf(last.text, Math.max(end - 1, 0))[1];
while (start < first.text.length && /\s/.test(first.text[start])) start++;
while (end > 0 && /\s/.test(last.text[end - 1])) end--;

const from = first.parts.filter(p => p.at <= start).pop();
const to = last.parts.filter(p => p.at < end).pop();
if (!from || !to) return false;
range.setStart(from.node, Math.min(start - from.at, from.node.length));
range.setEnd(to.node, Math.min(end - to.at, to.node.length));
selection.removeAllRanges();
selection.addRange(range);

const around = range.commonAncestorContainer;
const home = around.nodeType === Node.ELEMENT_NODE ? around : around.parentElement;
const plain = (x, y) => {
    const e = document.elementFromPoint(x, y);
    return !!e && home.contains(e) && !e.closest("a, button, input, select, textarea, label, summary, video, [onclick], [role=button], [role=link]");
};
// The page takes a tap near a link as one on the link, so first look for a place with some room.
for (const room of [16, 6, 0]) {
    for (const r of range.getClientRects()) {
        const y = r.top + r.height / 2;
        for (let x = r.left + 4; x < r.right - 4; x += 8) {
            if (![[0, 0], [-room, 0], [room, 0], [0, -room], [0, room]].every(([a, b]) => plain(x + a, y + b))) continue;
            const v = window.visualViewport;
            return (x - v.offsetLeft) / v.width + "," + (y - v.offsetTop) / v.height;
        }
    }
}
return "";
