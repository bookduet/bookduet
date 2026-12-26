// What BookDuet adds to Lirelle's reader page, which stays as it is: this script runs after the page's own, in the
// same document, and says and hears messages of its own the same way.
//
// Host -> page: window.duet.receive(jsonString), of type `style`, `measure`, `where`, `voice` or `at`
// Page -> host: `measured`, `where`, `voiceShown` and `at`, beside the page's own

import { Overlayer } from './foliate/overlayer.js'
import { contentsEntries } from './labels.js'

// A book can name this script too: in its own document there is nothing to do.
if (window.top !== window) throw new Error('Not the page of a book')

const view = document.getElementById('view')
const post = message => window.lirelleHost.postMessage(JSON.stringify(message))
const pause = () => new Promise(resolve => setTimeout(resolve, 0))

// ---------------------------------------------------------------- style

let style = { css: '', columns: 1, columnWidth: 720 }

// The engine keeps its layout in a closed shadow root and has no attribute for the columns of a page that is taller
// than it is wide, which an unfolded phone can be.
const roots = new WeakMap()
const attachShadow = Element.prototype.attachShadow
Element.prototype.attachShadow = function (options) {
    const root = attachShadow.call(this, options)
    if (this.localName === 'foliate-paginator') roots.set(this, root)
    return root
}

const layOut = renderer => {
    const top = roots.get(renderer)?.getElementById('top')
    top?.style.setProperty('--_max-column-count-portrait', String(style.columns))
    renderer.setAttribute('max-inline-size', `${style.columnWidth}px`)
}

// A chapter that sends its reader elsewhere after a while (`<meta http-equiv="refresh">`) gets nowhere, as nothing
// is loaded for it; but its page would be gone.
const Documents = new Set(['application/xhtml+xml', 'text/html', 'image/svg+xml'])

const keep = doc => {
    for (const meta of doc.querySelectorAll('[http-equiv]')) meta.removeAttribute('http-equiv')
    return doc
}

const keepReaderHere = book => {
    book.transformTarget?.addEventListener('data', ({ detail }) => {
        const { data, type } = detail
        if (!Documents.has(type)) return
        detail.data = Promise.resolve(data).then(text => typeof text === 'string' && /http-equiv/i.test(text)
            ? new XMLSerializer().serializeToString(keep(new DOMParser().parseFromString(text, type)))
            : text)
    })
    // Old Kindle books are written out by this alone.
    const { serializer } = book
    if (serializer) book.serializer = { serializeToString: doc => serializer.serializeToString(keep(doc)) }
}

const styled = new WeakMap()

customElements.whenDefined('foliate-paginator').then(() => {
    const { prototype } = customElements.get('foliate-paginator')
    const { open, setStyles } = prototype
    // The panel of a footnote is drawn by an engine of its own, always in one column.
    prototype.open = function (book) {
        if (view.renderer === this) keepReaderHere(book)
        open.call(this, book)
        if (view.renderer === this) layOut(this)
    }
    prototype.setStyles = function (css) {
        styled.set(this, css)
        setStyles.call(this, `${css}\n${style.css}`)
    }
})

// Pages that are pictures lie side by side or alone as the reader has it, whatever the book asks for.
customElements.whenDefined('foliate-fxl').then(() => {
    const { prototype } = customElements.get('foliate-fxl')
    const { open } = prototype
    prototype.open = function (book) {
        keepReaderHere(book)
        book.rendition = { ...book.rendition, spread: style.columns === 2 ? 'both' : 'none' }
        open.call(this, book)
    }
})

const setStyle = message => {
    const { css, columns, columnWidth } = message
    const other = css !== style.css
    style = { css, columns, columnWidth }
    const { renderer } = view
    if (!renderer || view.isFixedLayout) return
    if (other && styled.has(renderer)) renderer.setStyles(styled.get(renderer))
    layOut(renderer)
}

// ---------------------------------------------------------------- measuring

// The text of one section: where in it each of its text nodes begins.
const textOf = async index => {
    const doc = await view.book.sections[index].createDocument()
    const walker = doc.createTreeWalker(doc.body ?? doc.documentElement, NodeFilter.SHOW_TEXT)
    const nodes = []
    const starts = []
    let length = 0
    while (walker.nextNode()) {
        nodes.push(walker.currentNode)
        starts.push(length)
        length += walker.currentNode.length
    }
    return { index, doc, nodes, starts, length }
}

const isBefore = (node, other) => !!(node.compareDocumentPosition(other) & Node.DOCUMENT_POSITION_FOLLOWING)
    && !node.contains(other)

// How many characters of the section come before what [anchor] finds in it, an element or a range.
const lengthBefore = (text, anchor) => {
    const found = anchor?.(text.doc)
    if (!found || typeof found === 'number') return Math.round((found || 0) * text.length)
    let node = found
    let offset = 0
    if (!found.nodeType) {
        node = found.startContainer
        offset = found.startOffset
        if (node.nodeType !== Node.TEXT_NODE) {
            node = node.childNodes[offset] ?? node
            offset = 0
        }
    }
    let low = 0
    let high = text.nodes.length
    while (low < high) {
        const middle = (low + high) >> 1
        if (isBefore(text.nodes[middle], node)) low = middle + 1
        else high = middle
    }
    return (text.starts[low] ?? text.length) + (node.nodeType === Node.TEXT_NODE ? offset : 0)
}

const placeIn = (text, starts, anchor) => {
    const from = starts[text.index] ?? 0
    const share = (starts[text.index + 1] ?? 1) - from
    return from + (text.length ? lengthBefore(text, anchor) / text.length : 0) * share
}

// Answers [wanted], a list of { index, anchor, tell }, one section after the other, so that the page stays quick.
const placeAll = async (book, wanted, starts, onText = () => {}) => {
    const sections = Map.groupBy(wanted, one => one.index)
    for (const [index, there] of sections) {
        if (view.book !== book) return
        try {
            const text = await textOf(index)
            onText(text)
            for (const { anchor, tell } of there) tell(placeIn(text, starts, anchor))
        } catch (e) {
            console.warn(e)
        }
        await pause()
    }
}

const resolve = async target => {
    try {
        const found = await view.resolveNavigation(target)
        return Number.isInteger(found?.index) && view.book.sections[found.index]?.createDocument ? found : null
    } catch (e) {
        return null
    }
}

// The size of a section is known in bytes; its characters only from its text. The sections that have to be looked
// into for the contents tell how one goes into the other.
const measure = async () => {
    const { book } = view
    if (!book) return
    const starts = view.isFixedLayout ? book.sections.map((_, i) => i / book.sections.length) : view.getSectionFractions()
    const places = []
    const wanted = []
    for (const { id, href } of contentsEntries(book.toc)) {
        const found = await resolve(href)
        if (!found) continue
        if (found.anchor && !view.isFixedLayout) wanted.push({ ...found, tell: at => places.push({ id, at }) })
        else places.push({ id, at: starts[found.index] ?? 0 })
    }
    let bytes = 0
    let characters = 0
    const count = text => {
        bytes += book.sections[text.index].size || 0
        characters += text.length
    }
    if (!view.isFixedLayout) {
        await placeAll(book, wanted, starts, count)
        if (!characters) {
            const largest = book.sections.reduce((best, one, i) => one.size > book.sections[best].size ? i : best, 0)
            await placeAll(book, [{ index: largest, tell: () => {} }], starts, count)
        }
    }
    if (view.book !== book) return
    const total = book.sections.reduce((sum, one) => sum + (one.linear === 'no' ? 0 : one.size || 0), 0)
    post({ type: 'measured', starts, places, characters: bytes ? Math.round(characters / bytes * total) : 0 })
}

const where = async ({ asked, cfis }) => {
    const { book } = view
    const starts = view.isFixedLayout ? book.sections.map((_, i) => i / book.sections.length) : view.getSectionFractions()
    const places = {}
    const wanted = []
    for (const cfi of cfis) {
        const found = await resolve(cfi)
        if (!found) continue
        if (view.isFixedLayout) places[cfi] = starts[found.index]
        else wanted.push({ ...found, tell: at => { places[cfi] = at } })
    }
    await placeAll(book, wanted, starts)
    post({ type: 'where', asked, places })
}

// ---------------------------------------------------------------- a voice

const Voice = 'duet-voice'
const Tint = '.25'

const tellPage = message => window.lirelle.receive(JSON.stringify(message))

// The sentence that is said, and the document it is drawn in: each section has one of its own.
let said = null

const paint = (rects, { color }) => {
    const shape = Overlayer.highlight(rects)
    shape.removeAttribute('fill')
    shape.style.fill = color
    shape.style.opacity = Tint
    return shape
}

const contentOf = index => view.renderer?.getContents().find(one => one.index === index)

const draw = () => {
    // A page that is a picture has no words to mark.
    const content = said && !view.isFixedLayout && contentOf(said.index)
    const range = content?.doc && said.anchor?.(content.doc)
    said && (said.range = range?.startContainer ? range : null)
    if (said?.range && said.color) content.overlayer?.add(Voice, said.range, paint, said)
}

const wipe = () => {
    for (const { overlayer } of view.renderer?.getContents() ?? []) overlayer?.remove(Voice)
}

// A section is announced just before it can be drawn on.
view.addEventListener('create-overlay', () => setTimeout(draw, 0))

const isBeforeEnd = (range, other) => range.compareBoundaryPoints(Range.START_TO_END, other) > 0

// Whether the page has any of the sentence: a long one goes over two of them.
const isShown = () => {
    if (view.isFixedLayout) {
        const spreadOf = index => view.renderer.getSpreadOf(view.book.sections[index])?.index
        return spreadOf(said.index) === spreadOf(view.renderer.index)
    }
    if (!contentOf(said.index)) return false
    const page = view.lastLocation?.range
    const { range } = said
    if (!range || page?.startContainer.ownerDocument !== range.startContainer.ownerDocument) return false
    if (range.collapsed) return page.isPointInRange(range.startContainer, range.startOffset)
    return isBeforeEnd(range, page) && isBeforeEnd(page, range)
}

// Marks the sentence that a voice says and, when the page is to [follow], turns to it. Without a [cfi] nothing is
// said any more.
const voice = async ({ cfi, color, follow }) => {
    const asked = { cfi, color }
    said = asked
    const found = cfi && await resolve(cfi)
    if (said !== asked) return
    wipe()
    said = found ? { ...asked, ...found } : null
    if (!cfi) return
    draw()
    const shown = !!said && isShown()
    // Of two pages that belong together a narrow window has only one.
    if (shown && follow && view.isFixedLayout) view.renderer.goTo({ index: said.index })
    if (said && !shown && follow) tellPage({ type: 'goTo', cfi })
    else post({ type: 'voiceShown', shown })
}

// ---------------------------------------------------------------- a point of the page

// A finger is not exact, but beside a paragraph it means none.
const Slack = 8

const isAround = (rect, x, y) =>
    x >= rect.left - Slack && x <= rect.right + Slack && y >= rect.top - Slack && y <= rect.bottom + Slack

// The place of the letter at a point of the document, when there is one.
const letterAt = (doc, x, y) => {
    const caret = doc.caretRangeFromPoint(x, y)
    const node = caret?.startContainer
    if (node?.nodeType !== Node.TEXT_NODE) return null
    // The caret may be on either side of the letter.
    for (const start of [caret.startOffset, caret.startOffset - 1]) {
        if (start < 0 || start >= node.length) continue
        const letter = doc.createRange()
        letter.setStart(node, start)
        letter.setEnd(node, start + 1)
        if (![...letter.getClientRects()].some(rect => isAround(rect, x, y))) continue
        letter.collapse(true)
        return letter
    }
    return null
}

// What is at a point, both counted in parts of the window.
const at = ({ asked, x, y }) => {
    const answer = { type: 'at', asked, spoken: false }
    for (const { doc, index } of view.isFixedLayout ? [] : view.renderer?.getContents() ?? []) {
        const box = doc.defaultView.frameElement.getBoundingClientRect()
        const letter = letterAt(doc, x * window.innerWidth - box.left, y * window.innerHeight - box.top)
        if (!letter) continue
        answer.cfi = view.getCFI(index, letter)
        answer.spoken = said?.index === index && !!said.range?.isPointInRange(letter.startContainer, letter.startOffset)
    }
    post(answer)
}

// ---------------------------------------------------------------- bridge

const actions = { style: setStyle, measure, where, voice, at }

window.duet = {
    receive: json => {
        const message = JSON.parse(json)
        Promise.resolve(actions[message.type]?.(message)).catch(e => console.error(e))
    },
}
