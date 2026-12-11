import { useContext, useLayoutEffect, useState, type ReactNode } from "react";
import { HubTabsContext } from "./hubTabsContext";
import { cn } from "../../lib/utils";

export interface PageHeaderProps {
  title: ReactNode;
  description: string;
  actions?: ReactNode;
  className?: string;
}

export function PageHeader({
  title,
  description,
  actions,
  className,
}: PageHeaderProps) {
  // Inside a tabbed hub, the hub's tabs are drawn right under this heading.
  const hub = useContext(HubTabsContext);
  const [owner] = useState(() => Symbol("page-header"));
  const [ownsTabs, setOwnsTabs] = useState(false);
  const claim = hub?.claim;
  const release = hub?.release;
  // Claim once per hub (claim and release are stable); the tabs themselves may change every render.
  useLayoutEffect(() => {
    if (!claim || !release) return undefined;
    setOwnsTabs(claim(owner));
    return () => release(owner);
  }, [claim, release, owner]);
  return (
    <>
      <header className={cn("eds-page-header", className)}>
        <div>
          <h1 className="eds-page-header__title">{title}</h1>
          <p className="eds-page-header__description">{description}</p>
        </div>
        {actions ? <div className="eds-page-header__actions">{actions}</div> : null}
      </header>
      {ownsTabs && hub?.tabs}
    </>
  );
}

export default PageHeader;
