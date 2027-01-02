// Turns a page, or the text of a feed, into the pieces that Reader stores and draws. The page is parsed into a document
// that is never shown: its scripts don't run, and nothing in it is loaded.
"use strict";

const SKIP = new Set(["SCRIPT", "STYLE", "NOSCRIPT", "TEMPLATE", "SVG", "FORM", "BUTTON", "INPUT", "SELECT", "TEXTAREA", "OBJECT", "AUDIO", "CANVAS", "DIALOG", "NAV"]);
const INLINE = new Set(["A", "ABBR", "B", "BDI", "BDO", "CITE", "CODE", "DEL", "DFN", "EM", "FONT", "I", "INS", "KBD", "LABEL", "MARK", "Q", "S", "SAMP", "SMALL", "SPAN", "STRONG", "SUB", "SUP", "TIME", "U", "VAR", "WBR"]);
const MOST_BLOCKS = 2000, MOST_TEXT = 400000;

/** An address on the web, or null. */
function web(raw, base) {
  try {
    const url = new URL(raw, base);
    return /^https?:$/.test(url.protocol) ? url.href : null;
  } catch { return null; }
}

/** Words with their looks, with the white space that HTML doesn't show taken out. */
class Words {
  constructor() { this.spans = []; }
  add(raw, look) {
    let text = raw.replace(/[\s\u200b]+/g, " ");
    const before = this.spans[this.spans.length - 1];
    if (!before || /\s$/.test(before.text)) text = text.replace(/^ /, "");
    if (text) this.put(text, look);
  }
  line() {
    const before = this.spans[this.spans.length - 1];
    if (!before || before.text.endsWith("\n")) return;
    before.text = before.text.replace(/ $/, "") + "\n";
  }
  put(text, look) {
    const before = this.spans[this.spans.length - 1];
    if (before && ["strong", "emphasis", "code", "link"].every(it => before[it] === look[it])) before.text += text;
    else this.spans.push({ ...look, text });
  }
  /** What there is so far, and a fresh start. */
  take() {
    const spans = this.spans;
    this.spans = [];
    while (spans.length) {
      const last = spans[spans.length - 1];
      last.text = last.text.replace(/\s+$/, "");
      if (last.text) break;
      spans.pop();
    }
    return spans;
  }
}

const plain = spans => spans.map(it => it.text).join("");

class Blocks {
  constructor(base) { this.base = base; this.list = []; this.words = new Words(); this.length = 0; }

  push(block, length = 0) {
    if (this.list.length >= MOST_BLOCKS || this.length + length > MOST_TEXT) return;
    this.length += length;
    this.list.push(block);
  }
  flush() {
    const spans = this.words.take();
    if (spans.length) this.push({ type: "paragraph", text: spans }, plain(spans).length);
  }

  walk(node, look = {}) {
    for (const child of node.childNodes) {
      if (child.nodeType === 3) { this.words.add(child.data, look); continue; }
      if (child.nodeType !== 1) continue;
      const tag = child.tagName.toUpperCase();
      if (SKIP.has(tag) || child.hidden || child.getAttribute("aria-hidden") === "true" && tag !== "IMG" && !child.querySelector("img")) continue;
      if (INLINE.has(tag)) this.walk(child, this.look(child, tag, look));
      else if (tag === "BR") this.words.line();
      else this.block(child, tag);
    }
  }
  look(element, tag, look) {
    if (tag === "A") { const link = web(element.getAttribute("href"), this.base); return link && !(element.getAttribute("href") || "").startsWith("#") ? { ...look, link } : look; }
    if (tag === "B" || tag === "STRONG") return { ...look, strong: true };
    if (tag === "I" || tag === "EM" || tag === "CITE" || tag === "VAR" || tag === "DFN") return { ...look, emphasis: true };
    if (tag === "CODE" || tag === "KBD" || tag === "SAMP") return { ...look, code: true };
    return look;
  }

  block(element, tag) {
    if (tag === "IMG") return this.picture(element, null);
    this.flush();
    if (/^H[1-6]$/.test(tag)) {
      // Some sites keep a picture in a heading.
      for (const img of element.querySelectorAll("img")) this.picture(img, null);
      const text = this.inner(element);
      if (plain(text)) this.push({ type: "heading", text: plain(text).replace(/\n/g, " "), level: Math.max(2, +tag[1]) }, plain(text).length);
    } else if (tag === "BLOCKQUOTE") {
      const text = this.inner(element);
      if (text.length) this.push({ type: "quote", text }, plain(text).length);
    } else if (tag === "UL" || tag === "OL") {
      const items = [], pictures = [];
      this.points(element, items, pictures);
      if (items.length) this.push({ type: "points", items, numbered: tag === "OL" }, items.reduce((sum, it) => sum + plain(it).length, 0));
      for (const img of pictures) this.picture(img, null);
    } else if (tag === "PRE") {
      const text = element.textContent.replace(/\r\n?/g, "\n").replace(/^\n+|\s+$/g, "");
      if (text) this.push({ type: "code", text }, text.length);
    } else if (tag === "TABLE") this.table(element);
    else if (tag === "FIGURE") this.figure(element);
    else if (tag === "IFRAME" || tag === "VIDEO") {
      const url = video(element, this.base);
      if (url) this.push({ type: "video", url });
    } else if (tag === "PICTURE") { for (const img of element.querySelectorAll("img")) this.picture(img, null); }
    else this.walk(element);
    this.flush();
  }

  /** The words in an element that is one piece, however it is built. */
  inner(element) {
    const inner = new Words();
    const walk = (node, look) => {
      for (const child of node.childNodes) {
        if (child.nodeType === 3) { inner.add(child.data, look); continue; }
        if (child.nodeType !== 1) continue;
        const tag = child.tagName.toUpperCase();
        if (SKIP.has(tag) || tag === "IFRAME" || tag === "VIDEO") continue;
        if (tag === "BR") inner.line();
        else if (INLINE.has(tag)) walk(child, this.look(child, tag, look));
        else { inner.line(); walk(child, look); inner.line(); }
      }
    };
    walk(element, {});
    return inner.take();
  }

  points(list, items, pictures) {
    for (const item of list.children) {
      if (item.matches("ul, ol")) { this.points(item, items, pictures); continue; }
      const nested = [...item.querySelectorAll("ul, ol")].filter(it => it.parentElement.closest("ul, ol") === list);
      nested.forEach(it => it.remove());
      pictures.push(...item.querySelectorAll("img"));
      const text = this.inner(item);
      if (text.length && items.length < 500) items.push(text);
      nested.forEach(it => this.points(it, items, pictures));
    }
  }

  table(element) {
    const rows = [...element.rows].filter(it => it.closest("table") === element);
    const isLayout = element.querySelector("table, ul, ol, pre, blockquote, h1, h2, h3, h4, img") || Math.max(0, ...rows.map(it => it.cells.length)) < 2;
    if (isLayout) return this.walk(element);
    const cells = rows.slice(0, 100).map(row => [...row.cells].slice(0, 10).map(it => plain(this.inner(it)))).filter(row => row.some(it => it));
    const hasHeader = !!rows[0] && [...rows[0].cells].every(it => it.tagName.toUpperCase() === "TH");
    if (cells.length) this.push({ type: "table", rows: cells, hasHeader }, cells.flat().join("").length);
  }

  figure(element) {
    const caption = element.querySelector("figcaption");
    const words = caption ? plain(this.inner(caption)).replace(/\n/g, " ") : null;
    caption?.remove();
    const pictures = element.querySelectorAll("img");
    if (!pictures.length) { this.walk(element); this.flush(); if (words) this.push({ type: "paragraph", text: [{ text: words, emphasis: true }] }, words.length); return; }
    pictures.forEach((img, i) => this.picture(img, i === pictures.length - 1 ? words : null));
  }

  picture(img, caption) {
    const size = name => { const n = parseInt(img.getAttribute(name), 10); return n > 0 && n < 20000 ? n : null; };
    const width = size("width"), height = size("height");
    // Icons, and the dots that count visitors.
    if (width && width < 100 || height && height < 60) return;
    const url = source(img, this.base);
    // Part of the site's own looks, such as a badge.
    if (!url || /\/(?:themes|assets\/icons)\//.test(url)) return;
    if (this.list.some(it => it.type === "picture" && it.url === url)) return;
    this.flush();
    const description = (img.getAttribute("alt") || "").trim() || null;
    const link = web(img.closest("a")?.getAttribute("href") || undefined, this.base);
    this.push({ type: "picture", url, width, height, description, caption: caption || null, link });
  }
}

/** The picture itself where a site loads it late, and the size for a phone where there are several. */
function source(img, base) {
  const sets = [img.getAttribute("srcset"), img.getAttribute("data-srcset"), ...[...(img.closest("picture")?.querySelectorAll("source") || [])].map(it => it.getAttribute("srcset"))];
  const sized = sets.filter(Boolean).flatMap(set => [...set.matchAll(/(\S+)\s+(\d+)w/g)].map(it => ({ url: it[1].replace(/^,/, ""), width: +it[2] }))).sort((a, b) => a.width - b.width);
  const best = sized.find(it => it.width >= 1080) || sized[sized.length - 1];
  for (const raw of [best?.url, img.getAttribute("data-src"), img.getAttribute("data-lazy-src"), img.getAttribute("data-original"), img.getAttribute("src")]) {
    const url = raw && web(raw, base);
    if (url) return url;
  }
  return null;
}

/** Where a video can be watched, or null for what isn't one. */
function video(element, base) {
  const url = web(element.getAttribute("src") || element.getAttribute("data-src") || element.querySelector("source")?.getAttribute("src"), base);
  if (!url || element.tagName.toUpperCase() === "VIDEO") return url;
  const youtube = url.match(/^https:\/\/(?:www\.)?youtube(?:-nocookie)?\.com\/embed\/([\w-]{6,20})/);
  if (youtube) return `https://www.youtube.com/watch?v=${youtube[1]}`;
  const vimeo = url.match(/^https:\/\/player\.vimeo\.com\/video\/(\d+)/);
  return vimeo ? `https://vimeo.com/${vimeo[1]}` : null;
}

const textOf = block => block.text ? (typeof block.text === "string" ? block.text : plain(block.text)) : "";
const ASIDE = /\b(?:affiliate|newsletter|preferred source|subscribe (?:to|now)|sign up (?:for|to)|follow (?:us|me|him|her|them)\b|follow \w+:|you can (?:contact|reach)|got a (?:news )?tip|disclosure:|ftc:|join (?:our|us) )/i;
const MONEY = /\b(?:affiliate links?|(?:earn|receive|get) (?:an? )?(?:\w+ )?commission)\b/i;

const WORK = /^(?:,.{0,60}?,)? (?:(?:covers|writes|reports)\b|(?:is|was|has been) .{0,160}?\b(?:writer|reporter|editor|journalist|correspondent|columnist|critic|reviewer|contributor|author|blogger|producer|covering|writing|reporting)\b)/i;

const FOLLOW = /^follow (?:topics|authors)\b/i;
const CREDIT = /^(?:image|photo|photograph|illustration|picture|graphic)s?(?: credits?)?(?: by |: ?)/i;
const MONTH = "(?:jan(?:uary)?|feb(?:ruary)?|mar(?:ch)?|apr(?:il)?|may|june?|july?|aug(?:ust)?|sept?(?:ember)?|oct(?:ober)?|nov(?:ember)?|dec(?:ember)?)\\.?";
const DATE = new RegExp(`^(?:(?:updated|published|posted)(?: on)?:? )?(?:${MONTH} \\d{1,2},? \\d{4}|\\d{1,2} ${MONTH} \\d{4}|\\d{4}-\\d\\d-\\d\\d)(?:,? (?:at )?\\d{1,2}:\\d\\d ?(?:[ap]\\.?m\\.?)?(?: [a-z]{2,4})?)?$`, "i");

const same = (a, b) => a.trim().toLowerCase() === b.trim().toLowerCase();

/** The names in [author], and the one that [block] starts with if it leads to their page. */
function namesFor(block, author) {
  const names = (author || "").replace(/^by\s+/i, "").split(/\s*(?:,|&|\band\b)\s*/).filter(it => it.includes(" "));
  const first = block.text[0];
  if (/\/(?:authors?|staff|contributors?)\//.test(first?.link || "")) names.push(first.text.trim());
  return names.filter(Boolean);
}

/** Whether it says who wrote the article and nothing else: "Ada Field", "By Ada Field and Carl Reed". */
function isByline(block, author) {
  if (block.type !== "paragraph") return false;
  const text = textOf(block).trim();
  return text.length < 120 && (same(text.replace(/^by\s+/i, ""), (author || "").replace(/^by\s+/i, "")) || namesFor(block, author).some(it => same(text.replace(/^by\s+/i, ""), it)));
}

/** How many blocks from [at] on introduce who wrote the article. Some sites have the name in one and the rest in the next. */
function bioAt(blocks, at, author) {
  const short = block => block?.type === "paragraph" && textOf(block).trim().length <= 500;
  if (!short(blocks[at])) return 0;
  const text = textOf(blocks[at]).trim();
  if (namesFor(blocks[at], author).some(it => text.toLowerCase().startsWith(it.toLowerCase()) && WORK.test(text.slice(it.length)))) return 1;
  return isByline(blocks[at], author) && short(blocks[at + 1]) && WORK.test(" " + textOf(blocks[at + 1]).trim()) ? 2 : 0;
}

const MORE = /(?:see full bio|read more|read full bio)\W*$/i;

/** Where the lines about who wrote it begin after the end, or -1: the name, then at most a job, a few words about them and links. */
function aboutAuthor(blocks, author) {
  const text = block => textOf(block).trim();
  const starts = (it, i) => isByline(it, author) || bioAt(blocks, i, author) > 0
    || it.type === "paragraph" && text(it).length < 1000 && MORE.test(text(it)) && namesFor(it, author).some(name => text(it).toLowerCase().startsWith(name.toLowerCase()));
  const follows = it => it.type === "heading" || it.type === "points" && it.items.every(item => item[0].link)
    || it.type === "paragraph" && (text(it).length < 60 && !/[.!?\u2026"\u201d]$/.test(text(it)) || text(it).length < 1000 && MORE.test(text(it)) || text(it).length <= 500 && WORK.test(" " + text(it)));
  return blocks.findIndex((it, i) => i > 1 && i >= blocks.length - 6 && starts(it, i) && blocks.slice(i + 1).every(follows));
}

/** Takes out what some pages have before the article's own words: a menu's link, who wrote it and when, and lines that are there twice. */
function trimStart(blocks, title, lead, author) {
  // The same picture comes in many sizes, and from other servers.
  const name = url => decodeURIComponent(new URL(url).pathname.split("/").pop().replace(/%(?![0-9a-f]{2})/gi, "%25")).replace(/-\d+x\d+(?=\.\w+$)/, "");
  const seen = new Set();
  let hasPicture = false;
  for (let i = 0, left = 12; i < blocks.length && left > 0; left--) {
    const it = blocks[i], text = textOf(it).trim();
    if (it.type === "picture") {
      const isLead = !hasPicture && lead && name(it.url) && name(it.url) === name(lead);
      hasPicture = true;
      const next = blocks[i + 1], credit = next?.type === "paragraph" && textOf(next).trim();
      if (credit && credit.length < 160 && CREDIT.test(credit)) { it.caption ||= credit; blocks.splice(i + 1, 1); }
      if (isLead) blocks.splice(i, 1); else i++;
      continue;
    }
    if (it.type !== "paragraph" && it.type !== "heading") break;
    const bio = bioAt(blocks, i, author);
    if (bio) { blocks.splice(i, bio); continue; }
    if (/^skip to (?:the )?(?:main )?content$/i.test(text) || it.type === "heading" && title && same(text, title) || isByline(it, author) || DATE.test(text) || seen.has(text.toLowerCase())) { blocks.splice(i, 1); continue; }
    // The article has begun.
    if (text.length >= 200) break;
    seen.add(text.toLowerCase());
    i++;
  }
}

/** Takes out what sites add around an article: its title and lead again, who wrote it, and after its end lines about themselves, ads and lone links. */
function trim(blocks, title, lead, author) {
  trimStart(blocks, title, lead, author);
  // What can be followed is listed after the article, one short line each.
  const follow = blocks.findIndex((it, i) => i > 0 && i >= blocks.length - 12 && it.type === "paragraph" && FOLLOW.test(textOf(it)) && blocks.slice(i + 1).every(after => textOf(after).length < 60));
  if (follow > 0) blocks.length = follow;
  const about = aboutAuthor(blocks, author);
  if (about > 0) blocks.length = about;
  // Where the site says how it earns its money the article is over, and who wrote it may follow.
  const money = blocks.findIndex((it, i) => i > 2 && i >= blocks.length - 4 && it.type === "paragraph" && textOf(it).length < 320 && MONEY.test(textOf(it)));
  if (money > 0) blocks.length = money;
  for (;;) {
    const last = blocks[blocks.length - 1];
    if (!last) break;
    const text = textOf(last);
    const at = blocks.length - 1, bio = bioAt(blocks, at, author) || (at > 1 && bioAt(blocks, at - 1, author) === 2 ? 2 : 0);
    if (bio) { blocks.length -= bio; continue; }
    const isAside = at > 0 && isByline(last, author) || last.type === "paragraph" && (text.length < 320 && ASIDE.test(text) || text.length < 160 && last.text.every(it => it.link || !it.text.trim()))
      // More to read or to buy.
      || last.type === "points" && blocks.length > 4 && last.items.every(it => it[0].link)
      // A picture that leads somewhere else, and not to itself in full size.
      || last.type === "picture" && last.link && !/\.(?:jpe?g|png|webp|gif|avif)(?:$|\?)/i.test(last.link);
    if (!isAside && last.type !== "heading") break;
    blocks.pop();
  }
  for (const it of blocks) delete it.link;
  return blocks;
}

function count(blocks) {
  const text = blocks.map(it => it.type === "points" ? it.items.map(plain).join(" ") : textOf(it)).join(" ");
  // Chinese and Japanese don't put spaces between words, which are about two characters long.
  const dense = (text.match(/[\u3040-\u30ff\u3400-\u9fff]/g) || []).length;
  return text.replace(/[\u3040-\u30ff\u3400-\u9fff]+/g, " ").split(/\s+/).filter(Boolean).length + Math.round(dense / 2);
}

/** The text that came with a feed. It is the article already. */
function readFeed(html, url) {
  const page = new DOMParser().parseFromString(html, "text/html");
  const blocks = new Blocks(url);
  blocks.walk(page.body);
  blocks.flush();
  trim(blocks.list, null, null);
  return JSON.stringify({ blocks: blocks.list, words: count(blocks.list) });
}

/** The article on a page, or null if there is none. */
function readPage(page, url) {
  const meta = (...names) => { for (const name of names) { const at = page.querySelector(`meta[property="${name}"], meta[name="${name}"]`)?.getAttribute("content")?.trim(); if (at) return at; } return null; };
  const number = name => { const n = parseInt(meta(name), 10); return n > 0 && n < 20000 ? n : null; };
  const base = web(page.querySelector("base[href]")?.getAttribute("href"), url) || url;
  const lead = web(meta("og:image:secure_url", "og:image", "twitter:image") || undefined, base);
  const isFree = ![...page.querySelectorAll('script[type="application/ld+json"]')].some(it => /"isAccessibleForFree"\s*:\s*"?false/i.test(it.textContent));
  const about = {
    title: meta("og:title"), site: meta("og:site_name"), published: meta("article:published_time"), isFree,
    language: page.documentElement.getAttribute("lang") || null,
    lead: lead && meta("og:image", "og:image:secure_url", "twitter:image") ? { url: lead, width: number("og:image:width"), height: number("og:image:height"), description: meta("og:image:alt") } : null,
  };
  if (!page.querySelector("base[href]")) { const element = page.createElement("base"); element.href = url; page.head.prepend(element); }
  // Its own pictures, loaded late, come before Readability looks for them.
  const article = new Readability(page, { serializer: it => it, keepClasses: false }).parse();
  if (!article?.content) return JSON.stringify({ ...about, blocks: [], words: 0 });
  const blocks = new Blocks(base);
  blocks.walk(article.content);
  blocks.flush();
  const title = article.title || about.title;
  trim(blocks.list, title, about.lead?.url, article.byline);
  return JSON.stringify({ ...about, title, site: about.site || article.siteName, author: article.byline, summary: article.excerpt, published: about.published || article.publishedTime,
    language: about.language || article.lang, blocks: blocks.list, words: count(blocks.list) });
}

const readHtml = (html, url) => readPage(new DOMParser().parseFromString(html, "text/html"), url);
