import { useEffect } from "react";
import { useLocation } from "react-router-dom";
import { getTitleForPath } from "./routeTitles";

/**
 * RouteTitleListener automatically updates document.title based on the current location.
 */
export function RouteTitleListener(): null {
  const { pathname } = useLocation();

  useEffect(() => {
    const previousTitle = document.title;
    document.title = getTitleForPath(pathname);

    return () => {
      document.title = previousTitle;
    };
  }, [pathname]);

  return null;
}
