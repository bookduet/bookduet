// The page carries the answer it was made from: {"type":"next","value":{"data":{"search":{"page":[…]}}}}

export interface OnPage {
  __typename?: string;
  book?: { initUuid?: string; name?: string; authors?: { name?: string }[]; auditory?: { total?: number } };
}

const ANSWER = '"type":"next","value":';

/** What the search found. Null when the page has no answer in it. */
export function searchOn(html: string): OnPage[] | null {
  for (let at = html.indexOf(ANSWER); at >= 0; at = html.indexOf(ANSWER, at + 1)) {
    const page = (jsonAt(html, at + ANSWER.length) as { data?: { search?: { page?: OnPage[] } } } | null)?.data?.search?.page;
    if (page) return page;
  }
  return null;
}

/** The object that begins here, in a text that goes on after it. */
function jsonAt(text: string, start: number): unknown {
  let depth = 0;
  let quoted = false;
  for (let at = start; at < text.length; at++) {
    const sign = text[at];
    if (quoted) {
      if (sign === '\\') at++;
      else if (sign === '"') quoted = false;
    } else if (sign === '"') quoted = true;
    else if (sign === '{') depth++;
    else if (sign === '}' && --depth === 0) return parsed(text.slice(start, at + 1));
    if (depth === 0) return null;
  }
  return null;
}

function parsed(json: string): unknown {
  try {
    return JSON.parse(json);
  } catch {
    return null;
  }
}
