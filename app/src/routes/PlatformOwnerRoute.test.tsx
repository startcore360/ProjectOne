import { configureStore } from "@reduxjs/toolkit";
import { render, screen } from "@testing-library/react";
import { Provider } from "react-redux";
import { MemoryRouter, Route, Routes } from "react-router-dom";
import { describe, expect, it } from "vitest";
import authReducer, { setUser } from "../store/slices/authSlice";
import PlatformOwnerRoute from "./PlatformOwnerRoute";

function renderRoute(platformRole: "PRODUCT_OWNER" | "PLATFORM_ADMIN" | null) {
  const store = configureStore({ reducer: { auth: authReducer } });
  store.dispatch(setUser({
    id: "user-1",
    displayName: "Test user",
    tenantId: null,
    userType: null,
    platformRole,
    roleCode: null,
    roleName: null,
    photoUrl: null,
    mustChangePassword: false,
  }));

  return render(
    <Provider store={store}>
      <MemoryRouter initialEntries={["/role-previews"]}>
        <Routes>
          <Route element={<PlatformOwnerRoute />}>
            <Route path="/role-previews" element={<div>Role Preview Content</div>} />
          </Route>
          <Route path="/dashboard" element={<div>Dashboard</div>} />
        </Routes>
      </MemoryRouter>
    </Provider>,
  );
}

describe("PlatformOwnerRoute", () => {
  it("allows the Product Owner to open Role Preview", () => {
    renderRoute("PRODUCT_OWNER");
    expect(screen.getByText("Role Preview Content")).toBeInTheDocument();
  });

  it("redirects every other role away from Role Preview", () => {
    renderRoute("PLATFORM_ADMIN");
    expect(screen.getByText("Dashboard")).toBeInTheDocument();
    expect(screen.queryByText("Role Preview Content")).not.toBeInTheDocument();
  });

  it("redirects tenant users away from Role Preview", () => {
    renderRoute(null);
    expect(screen.getByText("Dashboard")).toBeInTheDocument();
    expect(screen.queryByText("Role Preview Content")).not.toBeInTheDocument();
  });
});
