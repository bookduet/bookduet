// What BookDuet adds to Lirelle's reader page, which stays as it is: this script runs after the page's own, in the
// same document, and says and hears messages of its own the same way.
//
// Host -> page: window.duet.receive(jsonString), of type `style`, `measure`, `where` or `voice`
// Page -> host: `measured` and `where`, beside the page's own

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

const Voice = 'voice'

const tellPage = message => window.lirelle.receive(JSON.stringify(message))

// Whether the page that is shown has the beginning of [cfi].
const isShown = async cfi => {
    const found = await resolve(cfi)
    const range = view.lastLocation?.range
    if (!found || !range) return false
    const { ownerDocument: doc } = range.startContainer
    if (!view.renderer.getContents().some(one => one.index === found.index && one.doc === doc)) return false
    const said = found.anchor?.(doc)
    return !!said?.startContainer && range.isPointInRange(said.startContainer, said.startOffset)
}

// Marks the sentence that a voice says and keeps the page with it; without a [cfi] nothing is said any more.
const voice = async ({ cfi, color }) => {
    if (!cfi) return tellPage({ type: 'removeHighlight', id: Voice })
    tellPage({ type: 'putHighlight', item: { id: Voice, cfi, color, note: false } })
    if (!await isShown(cfi)) tellPage({ type: 'goTo', cfi })
}

// ---------------------------------------------------------------- bridge

const actions = { style: setStyle, measure, where, voice }

window.duet = {
    receive: json => {
        const message = JSON.parse(json)
        Promise.resolve(actions[message.type]?.(message)).catch(e => console.error(e))
    },
}
