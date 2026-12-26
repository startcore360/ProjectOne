import { render, screen } from "@testing-library/react";
import { Provider } from "react-redux";
import { combineReducers, configureStore } from "@reduxjs/toolkit";
import { MemoryRouter } from "react-router-dom";
import { beforeEach, expect, it, vi } from "vitest";
import authReducer from "../store/slices/authSlice";
import { setTokens } from "../services/tokenStorage";
import AppRoutes from "./Routes";

vi.mock("../layout/AppLayout", async () => {
  const { Outlet } = await import("react-router-dom");
  return { default: () => <Outlet /> };
});
vi.mock("./ActionGate", () => ({ default: ({ children }: { children: React.ReactNode }) => <>{children}</> }));
vi.mock("../features/finance/pages/FeePaymentPortalPage", () => ({ default: () => <p>Payment page</p>, FeePaymentPortalPage: () => <p>Payment page</p> }));
vi.mock("../features/dashboard/pages/DashboardPage", () => ({ default: () => <p>Dashboard page</p> }));

beforeEach(() => { sessionStorage.clear(); setTokens("access", "refresh"); });

// The "Pay fees" links on the student and parent dashboards must open the payment page, not return to the dashboard.
it.each([["STUDENT", "/student/payments"], ["GUARDIAN", "/guardian/payments"]])("lets a signed-in %s open %s", async (userType, path) => {
  const auth = { ...authReducer(undefined, { type: "init" }), isAuthenticated: true, user: { id: "u1", userType, tenantId: "t1", mustChangePassword: false } };
  const store = configureStore({ reducer: combineReducers({ auth: authReducer }), preloadedState: { auth: auth as unknown as ReturnType<typeof authReducer> } });
  render(<Provider store={store}><MemoryRouter initialEntries={[path]}><AppRoutes /></MemoryRouter></Provider>);
  expect(await screen.findByText("Payment page")).toBeInTheDocument();
});
