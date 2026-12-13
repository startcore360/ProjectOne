import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { AxiosError, type AxiosResponse } from "axios";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { login } from "../../../services/authManager";
import { IDLE_LOGOUT_MESSAGE } from "../../../services/authManager";
import { setLogoutReason } from "../../../services/logoutNotice";
import { authService } from "../../../services/modules/authService";
import LoginPage from "./LoginPage";

vi.mock("../../../services/authManager", () => ({
  login: vi.fn(),
  IDLE_LOGOUT_MESSAGE: "You were signed out after inactivity. Please sign in again.",
}));
const mockedLogin = vi.mocked(login);

const challenge = (code: string, extra: Record<string, unknown> = {}) =>
  new AxiosError("401", "ERR_BAD_REQUEST", undefined, undefined, {
    status: 401,
    data: { code, error: "challenge", ...extra },
  } as AxiosResponse);

const renderPage = () => render(<MemoryRouter><LoginPage /></MemoryRouter>);

describe("LoginPage", () => {
  afterEach(cleanup);
  beforeEach(() => {
    vi.clearAllMocks();
    sessionStorage.clear();
    vi.spyOn(authService, "signInStatus").mockResolvedValue({ data: { status: "OPEN" } } as never);
  });

  it("shows that the school is suspended before sign-in", async () => {
    vi.spyOn(authService, "signInStatus").mockResolvedValueOnce({ data: { status: "SUSPENDED" } } as never);
    renderPage();
    expect(await screen.findByText(/This school is suspended/i)).toBeTruthy();
  });

  it("gives the same suspended message when sign-in is refused for a suspended school", async () => {
    mockedLogin.mockRejectedValueOnce(
      new AxiosError("403", "ERR_BAD_REQUEST", undefined, undefined, {
        status: 403,
        data: { code: "TENANT_SUSPENDED", error: "This school is suspended. Sign-in is turned off until it is restored. Contact your school office for help." },
      } as AxiosResponse),
    );
    renderPage();
    fireEvent.change(document.getElementById("login-email")!, { target: { value: "a@b.test" } });
    fireEvent.change(document.getElementById("login-password")!, { target: { value: "pw-123456" } });
    fireEvent.click(screen.getByRole("button", { name: /sign in/i }));
    expect(await screen.findByText(/This school is suspended/i)).toBeTruthy();
  });

  it("REG-I10-2: shows the signed-out-after-inactivity message once", () => {
    setLogoutReason(IDLE_LOGOUT_MESSAGE);
    renderPage();
    expect(screen.getByText(/signed out after inactivity/i)).toBeTruthy();
    expect(sessionStorage.getItem("logoutReason")).toBeNull();
  });

  it("REG-I01-1: MFA_REQUIRED opens the authenticator code step and resends with the code", async () => {
    mockedLogin.mockRejectedValueOnce(challenge("MFA_REQUIRED"));
    renderPage();
    fireEvent.change(document.getElementById("login-email")!, { target: { value: "a@b.test" } });
    fireEvent.change(document.getElementById("login-password")!, { target: { value: "pw-123456" } });
    fireEvent.click(screen.getByRole("button", { name: /sign in/i }));
    const codeField = await screen.findByLabelText(/Authenticator code/);

    mockedLogin.mockResolvedValueOnce({ mustChangePassword: false } as never);
    fireEvent.change(codeField, { target: { value: "123456" } });
    fireEvent.click(screen.getByRole("button", { name: /sign in/i }));
    await waitFor(() => expect(mockedLogin).toHaveBeenLastCalledWith("a@b.test", "pw-123456", "123456"));
  });

  it("REG-I01-5: MFA_ENROLMENT_REQUIRED shows the set-up link", async () => {
    mockedLogin.mockRejectedValueOnce(challenge("MFA_ENROLMENT_REQUIRED", { enrolmentUrl: "https://kc.test/realms/r/account" }));
    renderPage();
    fireEvent.change(document.getElementById("login-email")!, { target: { value: "a@b.test" } });
    fireEvent.change(document.getElementById("login-password")!, { target: { value: "pw-123456" } });
    fireEvent.click(screen.getByRole("button", { name: /sign in/i }));
    const link = await screen.findByRole("link", { name: /authenticator set-up page/i });
    expect(link.getAttribute("href")).toBe("https://kc.test/realms/r/account");
  });

  // ------------------------------------------------------------------ MFA-ENROL: in-app set-up

  const enrolmentChallenge = () =>
    challenge("MFA_ENROLMENT_REQUIRED", { enrolmentId: "a1b2c3d4e5f60718", qrCode: "iVBORw0KGgo=", secret: "ABCD EFGH" });

  const signInToSetUp = async () => {
    mockedLogin.mockRejectedValueOnce(enrolmentChallenge());
    renderPage();
    fireEvent.change(document.getElementById("login-email")!, { target: { value: "a@b.test" } });
    fireEvent.change(document.getElementById("login-password")!, { target: { value: "pw-123456" } });
    fireEvent.click(screen.getByRole("button", { name: /sign in/i }));
    await screen.findByText("Set up two-step login.");
  };

  it("MFA-ENROL-FE-1: shows the QR code and typed key in the app, not a Keycloak link", async () => {
    await signInToSetUp();
    const qr = screen.getByRole("img", { name: /QR code/i });
    expect(qr.getAttribute("src")).toBe("data:image/png;base64,iVBORw0KGgo=");
    expect(screen.getByText("ABCD EFGH")).toBeTruthy();
    expect(screen.queryByRole("link", { name: /authenticator set-up page/i })).toBeNull();
  });

  it("MFA-ENROL-FE-2: a confirmed code moves to the sign-in code step", async () => {
    const enrol = vi.spyOn(authService, "enrolMfa").mockResolvedValueOnce({
      data: { status: "ENROLLED", message: "Authenticator added. Enter the next code from your app to sign in." },
    } as never);
    await signInToSetUp();
    fireEvent.change(screen.getByLabelText(/Enter the 6-digit code/), { target: { value: "123456" } });
    fireEvent.click(screen.getByRole("button", { name: /confirm and continue/i }));

    await screen.findByLabelText(/Authenticator code/);
    expect(enrol).toHaveBeenCalledWith({ email: "a@b.test", password: "pw-123456", enrolmentId: "a1b2c3d4e5f60718", code: "123456" });
    expect(screen.getByText(/Authenticator added/)).toBeTruthy();
  });

  it("MFA-ENROL-FE-3: a wrong code stays on the set-up step with the server's message", async () => {
    vi.spyOn(authService, "enrolMfa").mockRejectedValueOnce(
      new AxiosError("400", "ERR_BAD_REQUEST", undefined, undefined, {
        status: 400,
        data: { code: "INVALID_ENROLMENT_CODE", error: "That code didn't match (4 attempts left)." },
      } as AxiosResponse),
    );
    await signInToSetUp();
    fireEvent.change(screen.getByLabelText(/Enter the 6-digit code/), { target: { value: "000000" } });
    fireEvent.click(screen.getByRole("button", { name: /confirm and continue/i }));

    await screen.findByText(/4 attempts left/);
    expect(screen.getByText("Set up two-step login.")).toBeTruthy();
  });

  it("MFA-ENROL-FE-4: an expired set-up goes back to the password step", async () => {
    vi.spyOn(authService, "enrolMfa").mockRejectedValueOnce(
      new AxiosError("410", "ERR_BAD_REQUEST", undefined, undefined, {
        status: 410,
        data: { code: "ENROLMENT_EXPIRED", error: "This set-up has expired. Sign in again to start over." },
      } as AxiosResponse),
    );
    await signInToSetUp();
    fireEvent.change(screen.getByLabelText(/Enter the 6-digit code/), { target: { value: "123456" } });
    fireEvent.click(screen.getByRole("button", { name: /confirm and continue/i }));

    await screen.findByText(/has expired/);
    expect(screen.getByText("Welcome back.")).toBeTruthy();
  });

  it("MFA-ENROL-FE-5: rejects a code that is not 6 digits without calling the server", async () => {
    const enrol = vi.spyOn(authService, "enrolMfa");
    await signInToSetUp();
    fireEvent.change(screen.getByLabelText(/Enter the 6-digit code/), { target: { value: "12" } });
    fireEvent.click(screen.getByRole("button", { name: /confirm and continue/i }));

    // Caught by the field rule: shown under the field and in the error summary.
    expect((await screen.findAllByText(/Enter the 6-digit code shown/)).length).toBeGreaterThan(0);
    expect(enrol).not.toHaveBeenCalled();
  });

  // ------------------------------------------------------------------ MFA-01: recovery

  const reachCodeStep = async () => {
    mockedLogin.mockRejectedValueOnce(challenge("MFA_REQUIRED"));
    renderPage();
    fireEvent.change(document.getElementById("login-email")!, { target: { value: "a@b.test" } });
    fireEvent.change(document.getElementById("login-password")!, { target: { value: "pw-123456" } });
    fireEvent.click(screen.getByRole("button", { name: /sign in/i }));
    await screen.findByLabelText(/Authenticator code/);
  };

  it("MFA-01-FE-1: 'Problem with your code?' explains the three ways back in", async () => {
    await reachCodeStep();
    fireEvent.click(screen.getByRole("button", { name: /Problem with your code/i }));
    const help = screen.getByRole("region", { name: /Help with your code/i });
    expect(help.textContent).toMatch(/correct time/i);
    expect(help.textContent).toMatch(/administrator to reset your two-step login/i);
    expect(help.textContent).toMatch(/Use a backup code instead/i);
  });

  it("MFA-01-FE-6: the backup code option is a visible button on the code step, no extra click needed", async () => {
    await reachCodeStep();
    const button = screen.getByRole("button", { name: /Use a backup code instead/i });
    expect(button.className).toContain("eds-button--secondary");
    expect(button.closest(".auth-options--mfa")).toBeInTheDocument();
  });

  it("MFA-01-FE-7: letters typed into the authenticator box move to the backup box, keeping what was typed", async () => {
    await reachCodeStep();
    fireEvent.change(screen.getByLabelText(/Authenticator code/), { target: { value: "mdj5m-td7px" } });

    const backupField = (await screen.findByLabelText(/Backup code/)) as HTMLInputElement;
    expect(backupField.value).toBe("MDJ5M-TD7PX");
    expect(screen.queryByLabelText(/Authenticator code/)).toBeNull();
  });

  it("MFA-01-FE-8: digits in the authenticator box still stop at 6", async () => {
    await reachCodeStep();
    const field = screen.getByLabelText(/Authenticator code/) as HTMLInputElement;
    fireEvent.change(field, { target: { value: "12345678" } });
    expect(field.value).toBe("123456");
  });

  it("MFA-01-FE-9: a wrong password on the backup step says the password failed, not the code", async () => {
    vi.spyOn(authService, "loginWithRecoveryCode").mockRejectedValueOnce(
      new AxiosError("401", "ERR_BAD_REQUEST", undefined, undefined, {
        status: 401,
        data: { code: "INVALID_CREDENTIALS", error: "Invalid credentials" },
      } as AxiosResponse),
    );
    await reachCodeStep();
    fireEvent.click(screen.getByRole("button", { name: /Use a backup code instead/i }));
    fireEvent.change(screen.getByLabelText(/Backup code/), { target: { value: "AAAAA-BBBBB" } });
    fireEvent.click(screen.getByRole("button", { name: /sign in/i }));

    expect(await screen.findByText(/email or password is wrong/i)).toBeTruthy();
    expect(screen.getByText(/backup code was not checked/i)).toBeTruthy();
  });

  it("MFA-01-FE-2: a backup code is sent instead of the authenticator code and leads to a new set-up", async () => {
    const backup = vi.spyOn(authService, "loginWithRecoveryCode").mockRejectedValueOnce(enrolmentChallenge());
    await reachCodeStep();
    fireEvent.click(screen.getByRole("button", { name: /Use a backup code/i }));
    fireEvent.change(screen.getByLabelText(/Backup code/), { target: { value: "k7qd4-9mxrt" } });
    fireEvent.click(screen.getByRole("button", { name: /sign in/i }));

    await screen.findByText("Set up two-step login.");
    expect(backup).toHaveBeenCalledWith("a@b.test", "pw-123456", "k7qd4-9mxrt");
    expect(screen.getByText(/Backup code accepted/)).toBeTruthy();
  });

  it("MFA-01-FE-3: a wrong backup code shows the server's message and stays on the backup step", async () => {
    vi.spyOn(authService, "loginWithRecoveryCode").mockRejectedValueOnce(
      new AxiosError("401", "ERR_BAD_REQUEST", undefined, undefined, {
        status: 401,
        data: { code: "INVALID_RECOVERY_CODE", error: "That backup code is not valid or was already used." },
      } as AxiosResponse),
    );
    await reachCodeStep();
    fireEvent.click(screen.getByRole("button", { name: /Use a backup code/i }));
    fireEvent.change(screen.getByLabelText(/Backup code/), { target: { value: "AAAAA-BBBBB" } });
    fireEvent.click(screen.getByRole("button", { name: /sign in/i }));

    expect(await screen.findByText(/not valid or was already used/)).toBeTruthy();
    expect(screen.getByLabelText(/Backup code/)).toBeTruthy();
  });

  it("MFA-01-FE-4: a malformed backup code is caught before anything is sent", async () => {
    const backup = vi.spyOn(authService, "loginWithRecoveryCode");
    await reachCodeStep();
    fireEvent.click(screen.getByRole("button", { name: /Use a backup code/i }));
    fireEvent.change(screen.getByLabelText(/Backup code/), { target: { value: "ABC" } });
    fireEvent.click(screen.getByRole("button", { name: /sign in/i }));

    expect((await screen.findAllByText(/Enter a backup code, like/))[0]).toBeTruthy();
    expect(backup).not.toHaveBeenCalled();
  });

  it("MFA-01-FE-5: after set-up the backup codes are shown once and must be confirmed as saved", async () => {
    vi.spyOn(authService, "enrolMfa").mockResolvedValueOnce({
      data: { status: "ENROLLED", message: "ok", recoveryCodes: ["AAAAA-BBBBB", "CCCCC-DDDDD"] },
    } as never);
    await signInToSetUp();
    fireEvent.change(screen.getByLabelText(/Enter the 6-digit code/), { target: { value: "123456" } });
    fireEvent.click(screen.getByRole("button", { name: /confirm and continue/i }));

    await screen.findByText("Save your backup codes.");
    expect(screen.getByText("AAAAA-BBBBB")).toBeTruthy();
    const continueButton = screen.getByRole("button", { name: /Continue to sign in/i });
    expect((continueButton as HTMLButtonElement).disabled).toBe(true);

    fireEvent.click(screen.getByLabelText(/I have saved these codes/));
    fireEvent.click(screen.getByRole("button", { name: /Continue to sign in/i }));
    await screen.findByLabelText(/Authenticator code/);
    expect(screen.queryByText("AAAAA-BBBBB")).toBeNull();
  });
  it("shows the dedicated account-locked state after the lockout response", async () => {
    mockedLogin.mockRejectedValueOnce(challenge("LOCKED", { error: "Locked for 30 minutes." }));
    renderPage();
    fireEvent.change(document.getElementById("login-email")!, { target: { value: "a@b.test" } });
    fireEvent.change(document.getElementById("login-password")!, { target: { value: "wrong" } });
    fireEvent.click(screen.getByRole("button", { name: /sign in/i }));
    expect(await screen.findByText("Please try again later.")).toBeTruthy();
    expect(screen.getByRole("alert").textContent).toContain("Locked for 30 minutes.");
    expect(screen.getByRole("button", { name: /back to sign in/i })).toBeTruthy();
  });

  it("shows the dedicated password-expired state", async () => {
    mockedLogin.mockRejectedValueOnce(challenge("PASSWORD_EXPIRED", { error: "Password expired." }));
    renderPage();
    fireEvent.change(document.getElementById("login-email")!, { target: { value: "a@b.test" } });
    fireEvent.change(document.getElementById("login-password")!, { target: { value: "old-password" } });
    fireEvent.click(screen.getByRole("button", { name: /sign in/i }));
    expect(await screen.findByText("Update your password.")).toBeTruthy();
    expect(screen.getByRole("alert").textContent).toContain("Password expired.");
  });

});
