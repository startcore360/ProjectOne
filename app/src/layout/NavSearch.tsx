import { useEffect, useId, useMemo, useRef, useState } from "react";
import { useNavigate } from "react-router-dom";
import { Icon } from "../components/ui/Icon";
import { searchNav, type NavFeature } from "./navFeatures";

type Page = { label: string; to: string; group: string };

/** The label with the typed words in bold, so you see why it matched. */
function Marked({ text, query }: { text: string; query: string }) {
  const words = query.toLowerCase().split(/s+/).filter(Boolean).map((word) => word.replace(/[.*+?^${}()|[]\]/g, "\type Page = { label: string; to: string; group: string };"));
  if (words.length === 0) return <>{text}</>;
  return <>{text.split(new RegExp(`(${words.join("|")})`, "ig")).map((part, index) => index % 2 === 1 ? <mark key={index}>{part}</mark> : part)}</>;
}

/**
 * Search box in the top bar. You type in it directly and results drop down under it (no pop-up window).
 * It finds pages and things to do inside pages, and only offers what this person's menu already allows.
 * Ctrl+K or "/" jumps into the box, arrow keys move, Enter opens, Esc closes.
 */
export function NavSearch({ pages, features }: { pages: readonly Page[]; features: readonly NavFeature[] }) {
  const navigate = useNavigate();
  const [query, setQuery] = useState("");
  const [open, setOpen] = useState(false);
  const [active, setActive] = useState(0);
  const [focused, setFocused] = useState(false);
  const listId = useId();
  const boxRef = useRef<HTMLDivElement>(null);
  const inputRef = useRef<HTMLInputElement>(null);
  // Pages first, then actions; the arrow keys follow the order shown on screen.
  const hits = useMemo(() => {
    const found = searchNav(query, pages, features);
    return [...found.filter((hit) => hit.kind === "page"), ...found.filter((hit) => hit.kind === "action")];
  }, [query, pages, features]);
  const showPanel = open && query.trim() !== "";

  useEffect(() => {
    const onKey = (event: KeyboardEvent) => {
      const typing = (event.target as HTMLElement | null)?.closest?.("input, textarea, select, [contenteditable=true]");
      if ((event.key === "k" && (event.ctrlKey || event.metaKey)) || (event.key === "/" && !typing)) {
        event.preventDefault();
        inputRef.current?.focus();
        setOpen(true);
      }
    };
    const onPointer = (event: MouseEvent) => {
      if (boxRef.current && !boxRef.current.contains(event.target as Node)) setOpen(false);
    };
    window.addEventListener("keydown", onKey);
    document.addEventListener("mousedown", onPointer);
    return () => { window.removeEventListener("keydown", onKey); document.removeEventListener("mousedown", onPointer); };
  }, []);

  useEffect(() => { setActive(0); }, [query]);

  const go = (to: string) => { setOpen(false); setQuery(""); inputRef.current?.blur(); navigate(to); };
  const onInputKey = (event: React.KeyboardEvent) => {
    if (event.key === "ArrowDown") { event.preventDefault(); setOpen(true); setActive((index) => Math.min(index + 1, hits.length - 1)); }
    else if (event.key === "ArrowUp") { event.preventDefault(); setActive((index) => Math.max(index - 1, 0)); }
    else if (event.key === "Enter" && showPanel && hits[active]) { event.preventDefault(); go(hits[active].to); }
    else if (event.key === "Escape") { if (query) setQuery(""); else inputRef.current?.blur(); setOpen(false); }
  };

  return (
    <div className="app-topsearch" ref={boxRef}>
      <label className="app-topsearch__box" title="Search (Ctrl K)">
        <Icon name="search" size={15} />
        <span className="sr-only">Search pages and actions</span>
        <input
          ref={inputRef}
          role="combobox"
          aria-expanded={showPanel}
          aria-controls={listId}
          aria-autocomplete="list"
          aria-activedescendant={showPanel && hits[active] ? `${listId}-${active}` : undefined}
          value={query}
          onChange={(event) => { setQuery(event.target.value); setOpen(true); }}
          onFocus={() => { setOpen(true); setFocused(true); }}
          onBlur={() => setFocused(false)}
          onKeyDown={onInputKey}
          placeholder={focused ? "Try “add student” or “fees”" : "Search pages or actions…"}
          autoComplete="off"
        />
      </label>
      {showPanel && (
        <div className="app-topsearch__panel">
          {hits.length === 0 ? (
            <p className="app-topsearch__empty" role="status">No page or action matches “{query}”. Try a shorter word.</p>
          ) : (
            <>
              <ul id={listId} role="listbox" aria-label="Search results">
                {hits.map((hit, index) => (
                  <li key={hit.key} id={`${listId}-${index}`} role="option" aria-selected={index === active}
                    className={index === active ? "is-active" : undefined}
                    onMouseEnter={() => setActive(index)} onMouseDown={(event) => event.preventDefault()} onClick={() => go(hit.to)}>
                    {(index === 0 || hits[index - 1].kind !== hit.kind) && <span className="app-topsearch__heading" aria-hidden="true">{hit.kind === "page" ? "Pages" : "Actions"}</span>}
                    <span className="app-topsearch__row">
                      <strong><Marked text={hit.label} query={query} /></strong>
                      <small>{hit.kind === "action" ? `In ${hit.where}` : hit.where}</small>
                    </span>
                  </li>
                ))}
              </ul>
              <p className="app-topsearch__hint" aria-hidden="true">↑ ↓ to move · Enter to open · Esc to close</p>
            </>
          )}
        </div>
      )}
    </div>
  );
}
