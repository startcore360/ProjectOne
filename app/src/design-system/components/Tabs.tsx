import { useCallback, useEffect, useRef, useState } from "react";
import { Icon } from "../../components/ui/Icon";

export interface TabItem {
  id: string;
  label: string;
  count?: number;
  disabled?: boolean;
}

export interface TabsProps {
  items: TabItem[];
  activeId: string;
  onChange: (id: string) => void;
  className?: string;
  ariaLabel?: string;
  tabRole?: "tab" | "button";
}

export function Tabs({
  items,
  activeId,
  onChange,
  className = "",
  ariaLabel = "Navigation tabs",
  tabRole = "tab",
}: TabsProps) {
  const isTabList = tabRole === "tab";
  const listRef = useRef<HTMLDivElement>(null);
  const [more, setMore] = useState({ left: false, right: false });

  // More tabs than fit: show a fade and an arrow on the side that has hidden tabs, on a phone and on a laptop.
  const measure = useCallback(() => {
    const el = listRef.current;
    if (!el) return;
    // A quiet fade and chevron on the side that has hidden tabs. No numbers: they only add noise.
    const left = el.scrollLeft > 4;
    const right = el.scrollLeft + el.clientWidth < el.scrollWidth - 4;
    setMore((current) => (current.left === left && current.right === right ? current : { left, right }));
  }, []);

  useEffect(() => {
    measure();
    const el = listRef.current;
    if (!el || typeof ResizeObserver === "undefined") return undefined;
    const observer = new ResizeObserver(measure);
    observer.observe(el);
    return () => observer.disconnect();
  }, [measure, items.length]);

  // Keep the chosen tab in view, for example when it was picked from a link or by the keyboard.
  useEffect(() => {
    listRef.current?.querySelector<HTMLElement>("[data-active=\"true\"]")?.scrollIntoView?.({ block: "nearest", inline: "nearest" });
    measure();
  }, [activeId, measure]);

  const scrollBy = (direction: 1 | -1) => {
    const el = listRef.current;
    el?.scrollBy?.({ left: direction * Math.max(120, el.clientWidth * 0.6), behavior: "smooth" });
  };

  return (
    <div className="app-tabs-wrap" data-more-left={more.left} data-more-right={more.right}>
    {more.left && <button type="button" className="app-tabs__arrow app-tabs__arrow--left" tabIndex={-1} aria-label="Show earlier tabs" onClick={() => scrollBy(-1)}><Icon name="chevron-left" size={16} /></button>}
    <div
      ref={listRef}
      onScroll={measure}
      role={isTabList ? "tablist" : "group"}
      aria-label={ariaLabel}
      className={`app-tabs ${className}`.trim()}
    >
      {items.map((tab) => {
        const isActive = tab.id === activeId;
        return (
          <button
            key={tab.id}
            role={isTabList ? "tab" : undefined}
            id={`tab-${tab.id}`}
            aria-selected={isTabList ? isActive : undefined}
            aria-pressed={!isTabList ? isActive : undefined}
            aria-controls={isTabList ? `panel-${tab.id}` : undefined}
            tabIndex={isTabList ? (isActive ? 0 : -1) : undefined}
            data-active={isActive}
            disabled={tab.disabled}
            onClick={() => onChange(tab.id)}
            onKeyDown={(event) => {
              if (!isTabList || !["ArrowRight", "ArrowLeft", "Home", "End"].includes(event.key)) return;
              const enabledTabs = Array.from(
                event.currentTarget.parentElement?.querySelectorAll<HTMLButtonElement>(
                  '[role="tab"]:not(:disabled)',
                ) ?? [],
              );
              if (enabledTabs.length === 0) return;
              const currentIndex = enabledTabs.indexOf(event.currentTarget);
              const nextIndex = event.key === "Home"
                ? 0
                : event.key === "End"
                  ? enabledTabs.length - 1
                  : (currentIndex + (event.key === "ArrowRight" ? 1 : -1) + enabledTabs.length) % enabledTabs.length;
              event.preventDefault();
              enabledTabs[nextIndex].focus();
              onChange(enabledTabs[nextIndex].id.replace(/^tab-/, ""));
            }}
            className="app-tabs__tab"
          >
            <span>{tab.label}</span>
            {typeof tab.count === "number" && (
              <span className="app-tabs__count">
                {tab.count}
              </span>
            )}
          </button>
        );
      })}
    </div>
    {more.right && <button type="button" className="app-tabs__arrow app-tabs__arrow--right" tabIndex={-1} aria-label="Show more tabs" onClick={() => scrollBy(1)}><Icon name="chevron-right" size={16} /></button>}
    </div>
  );
}

export default Tabs;
