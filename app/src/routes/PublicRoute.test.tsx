import { describe, expect, it, vi, afterEach } from "vitest";
import { render, screen, fireEvent } from "@testing-library/react";
import { MemoryRouter, Route, Routes } from "react-router-dom";
import { Provider } from "react-redux";
import { configureStore } from "@reduxjs/toolkit";
import PublicRoute from "./PublicRoute";
import authReducer from "../store/slices/authSlice";

function setup() {
  const store = configureStore({ reducer: { auth: authReducer } });
  render(
    <Provider store={store}>
      <MemoryRouter initialEntries={["/login"]}>
        <Routes>
          <Route element={<PublicRoute />}>
            <Route path="/login" element={<p>Login screen</p>} />
          </Route>
          <Route path="/" element={<p>Home</p>} />
        </Routes>
      </MemoryRouter>
    </Provider>,
  );
}

describe("PublicRoute", () => {
  afterEach(() => sessionStorage.clear());

  it("shows the login page to a signed-out visitor", () => {
    setup();
    expect(screen.getByText("Login screen")).toBeInTheDocument();
  });

  it("leaves the login page when the browser restores it from cache and a session exists", () => {
    const replace = vi.fn();
    const original = window.location;
    Object.defineProperty(window, "location", { configurable: true, value: { ...original, replace } });
    sessionStorage.setItem("accessToken", "t");
    vi.spyOn(Storage.prototype, "getItem").mockReturnValue("t");
    setup();
    const event = new Event("pageshow") as PageTransitionEvent;
    Object.defineProperty(event, "persisted", { value: true });
    fireEvent(window, event);
    expect(replace).toHaveBeenCalledWith("/");
    vi.restoreAllMocks();
    Object.defineProperty(window, "location", { configurable: true, value: original });
  });
});
