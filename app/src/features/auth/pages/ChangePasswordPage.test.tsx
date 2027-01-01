import { fireEvent, render, screen } from "@testing-library/react";
import { Provider } from "react-redux";
import { configureStore } from "@reduxjs/toolkit";
import { MemoryRouter } from "react-router-dom";
import { afterEach, describe, expect, it, vi } from "vitest";
import authReducer from "../../../store/slices/authSlice";
import { changePassword, idleLogout, logout } from "../../../services/authManager";
import { SESSION_IDLE_LIMIT_MS } from "../../../services/inactivityTracker";
import ChangePasswordPage from "./ChangePasswordPage";

vi.mock("../../../services/authManager", () => ({
  changePassword: vi.fn(),
  logout: vi.fn(),
  idleLogout: vi.fn(),
}));

describe("ChangePasswordPage", () => {
  afterEach(() => vi.useRealTimers());

  it("REG-I10-1: idle on the change-password screen signs the user out with a reason", () => {
    vi.useFakeTimers();
    const store = configureStore({ reducer: { auth: authReducer } });
    render(
      <Provider store={store}><MemoryRouter><ChangePasswordPage /></MemoryRouter></Provider>,
    );
    vi.advanceTimersByTime(SESSION_IDLE_LIMIT_MS + 1000);
    expect(vi.mocked(idleLogout)).toHaveBeenCalledTimes(1);
    expect(vi.mocked(logout)).not.toHaveBeenCalled();
  });
});

describe("ChangePasswordPage password rules", () => {
  function renderPage() {
    const store = configureStore({ reducer: { auth: authReducer } });
    render(
      <Provider store={store}><MemoryRouter><ChangePasswordPage /></MemoryRouter></Provider>,
    );
  }

  function fill(newPassword: string) {
    fireEvent.change(screen.getByLabelText(/^Current password/), { target: { value: "OldPassword!1" } });
    fireEvent.change(screen.getByLabelText(/^New password/), { target: { value: newPassword } });
    fireEvent.change(screen.getByLabelText(/^Confirm new password/), { target: { value: newPassword } });
    fireEvent.click(screen.getByRole("button", { name: "Save new password" }));
  }

  it("PL-01: does not send a password the server would refuse", () => {
    vi.mocked(changePassword).mockClear();
    renderPage();
    fill("short123");
    expect(screen.getByText("Your new password does not meet all the rules below.")).toBeInTheDocument();
    expect(changePassword).not.toHaveBeenCalled();
  });

  it("PL-01: sends a password that meets every rule and hides the internal rule number", async () => {
    vi.mocked(changePassword).mockRejectedValueOnce({
      isAxiosError: true,
      response: { data: { error: "Rule R2-12: Common and dictionary passwords are not permitted." } },
    });
    renderPage();
    fill("Longer-Passw0rd!");
    expect(await screen.findByText("Common and dictionary passwords are not permitted.")).toBeInTheDocument();
  });
});
