import { render, screen } from "@testing-library/react";
import { configureStore } from "@reduxjs/toolkit";
import { Provider } from "react-redux";
import { MemoryRouter } from "react-router-dom";
import { describe, expect, it } from "vitest";
import authReducer, { setUser } from "../store/slices/authSlice";
import NotFoundPage from "./NotFoundPage";

function renderAt(path: string, signedIn: boolean) {
  const store = configureStore({ reducer: { auth: authReducer } });
  if (signedIn) {
    store.dispatch(setUser({
      id: "u1", displayName: "Teacher", tenantId: "t1", userType: "STAFF", platformRole: null,
      roleCode: "CLASS_TEACHER", roleName: "Class Teacher", photoUrl: null, mustChangePassword: false,
    }));
  }
  return render(<Provider store={store}><MemoryRouter initialEntries={[path]}><NotFoundPage /></MemoryRouter></Provider>);
}

describe("NotFoundPage", () => {
  it("explains the missing page and offers the dashboard to a signed-in person", () => {
    renderAt("/no/such/page", true);
    expect(screen.getByRole("heading", { name: "We could not find that page" })).toBeInTheDocument();
    expect(screen.getByText(/\/no\/such\/page/)).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "Go to my dashboard" })).toHaveAttribute("href", "/dashboard");
  });

  it("offers sign-in to a visitor who is not signed in", () => {
    renderAt("/oops", false);
    expect(screen.getByRole("link", { name: "Go to sign in" })).toHaveAttribute("href", "/login");
  });
});
