// FE-SEC-007: fonts are served from this app, not Google.
import "@fontsource/dm-sans/400.css";
import "@fontsource/dm-sans/500.css";
import "@fontsource/dm-sans/600.css";
import "@fontsource/dm-sans/700.css";
import "@fontsource/dm-sans/800.css";
import "@fontsource/manrope/600.css";
import "@fontsource/manrope/700.css";
import "@fontsource/manrope/800.css";
import "@fontsource/noto-sans-devanagari/400.css";
import "@fontsource/noto-sans-devanagari/700.css";
import "@fontsource/noto-sans-kannada/400.css";
import "@fontsource/noto-sans-kannada/700.css";
import { StrictMode } from "react";
import { createRoot } from "react-dom/client";
import { Provider } from "react-redux";
import { BrowserRouter } from "react-router-dom";
import App from "./App";
import { initTheme } from "./lib/theme";
import { installTrimOnBlur } from "./lib/trimInputs";
import { installSelectNumberOnFocus } from "./lib/selectNumberOnFocus";
import { bootstrapAuth } from "./services/bootstrapAuth";
import { setupAxiosInterceptors } from "./services/axiosInterceptor";
import { getAccessToken } from "./services/tokenStorage";
import { clearUser } from "./store/slices/authSlice";
import { setPlatformPermissions } from "./store/slices/platformPermissionsSlice";
import { clearTenantPermissions } from "./store/slices/tenantPermissionsSlice";
import { store } from "./store";
import { isSharedLandingHost } from "./lib/tenantHost";
import "./main.css";

initTheme();
// Remove spaces at the start and end of anything typed or pasted into a text box (see lib/trimInputs.ts).
installTrimOnBlur();
// Typing in a number box replaces its prefilled value instead of adding to it (see lib/selectNumberOnFocus.ts).
installSelectNumberOnFocus();

// Prevent Vite dev server from auto-reloading when mobile browsers background the tab
// (which drops the HMR WebSocket connection while the user switches to an Authenticator app)
if (import.meta.hot) {
  import.meta.hot.on("vite:ws:disconnect", () => {
    // Halts Vite's internal reconnect polling from calling location.reload()
    throw new Error("[Vite HMR] Disconnect reload suppressed to preserve mobile form state.");
  });
}

// Install the response interceptor before bootstrapAuth makes its first API call.
// Without this, expired access tokens cannot use the refresh flow during the session.
setupAxiosInterceptors();

const rootElement = document.getElementById("root")!;
const renderApp = () => {
  createRoot(rootElement).render(
    <StrictMode>
      <Provider store={store}>
        <BrowserRouter>
          <App />
        </BrowserRouter>
      </Provider>
    </StrictMode>,
  );
};

if (!getAccessToken()) {
  store.dispatch(clearUser());
  store.dispatch(setPlatformPermissions(null));
  store.dispatch(clearTenantPermissions());
  // An unauthenticated visit on the shared landing host renders LandingPage (routes/Routes.tsx's
  // RootEntry) - its own lazy chunk otherwise only starts downloading once React gets there,
  // which is the one navigation nobody else prefetches (unlike the post-login dashboard chunk,
  // started during the sign-in request itself). Start it now, in parallel with renderApp(),
  // so the RootEntry Suspense fallback rarely has anything left to wait for by the time it runs.
  if (isSharedLandingHost(window.location.hostname)) {
    void import("./features/landing/LandingPage");
  }
  renderApp();
} else {
  // Always render, even if hydration fails. If bootstrapAuth() rejected we used to never call
  // renderApp, so React never mounted and the static index.html splash stayed on screen forever
  // (CI-012 "page stuck on splash"). finally() runs renderApp on both success and failure; a
  // failed session just lands the user on the login page instead of a frozen logo.
  void bootstrapAuth().finally(renderApp);
}
