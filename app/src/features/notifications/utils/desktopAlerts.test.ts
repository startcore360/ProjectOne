import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { desktopAlertState, disableDesktopAlerts, routeForNotification, showDesktopAlert } from "./desktopAlerts";

type FakeAlert = { title: string; options: Record<string, unknown>; onclick?: () => void; close: () => void };

function fakeNotification(permission: string) {
  const created: FakeAlert[] = [];
  class FakeNotification {
    static permission = permission;
    static requestPermission = vi.fn();
    onclick?: () => void;
    close = vi.fn();
    title: string;
    options: Record<string, unknown>;
    constructor(title: string, options: Record<string, unknown>) {
      this.title = title;
      this.options = options;
      created.push(this as unknown as FakeAlert);
    }
  }
  vi.stubGlobal("Notification", FakeNotification);
  return created;
}

describe("desktop alerts", () => {
  beforeEach(() => localStorage.clear());
  afterEach(() => vi.unstubAllGlobals());

  it("reports each state the bell has to show", () => {
    fakeNotification("default");
    expect(desktopAlertState()).toBe("ask");
    vi.unstubAllGlobals();
    fakeNotification("denied");
    expect(desktopAlertState()).toBe("blocked");
    vi.unstubAllGlobals();
    fakeNotification("granted");
    expect(desktopAlertState()).toBe("on");
    expect(disableDesktopAlerts()).toBe("off");
  });

  it("shows an alert only when the tab is in the background, and opens the right screen on click", () => {
    const created = fakeNotification("granted");
    const navigate = vi.fn();
    vi.spyOn(document, "hasFocus").mockReturnValue(true);
    expect(showDesktopAlert({ notificationId: "n1", title: "Fee due" }, "GUARDIAN", navigate)).toBe(false);
    vi.spyOn(document, "hasFocus").mockReturnValue(false);
    expect(showDesktopAlert({ notificationId: "n1", title: "Fee overdue", body: "Pay now", entityType: "STUDENT_INSTALLMENT" }, "GUARDIAN", navigate)).toBe(true);
    expect(created[0].title).toBe("Fee overdue");
    created[0].onclick?.();
    expect(navigate).toHaveBeenCalledWith("/guardian/payments");
  });

  it("never shows an alert when switched off or without a title", () => {
    fakeNotification("granted");
    vi.spyOn(document, "hasFocus").mockReturnValue(false);
    disableDesktopAlerts();
    expect(showDesktopAlert({ title: "x" }, "STAFF", vi.fn())).toBe(false);
    localStorage.clear();
    expect(showDesktopAlert({}, "STAFF", vi.fn())).toBe(false);
  });

  it("routes each kind of notification by who is reading it", () => {
    expect(routeForNotification("APPROVAL_REQUEST", "STAFF")).toBe("/approvals");
    expect(routeForNotification("STUDENT_INSTALLMENT", "STUDENT")).toBe("/student/payments");
    expect(routeForNotification("STUDENT_INSTALLMENT", "STAFF")).toBe("/finance/invoices");
    expect(routeForNotification("RESULT_PUBLICATION", "GUARDIAN")).toBe("/guardian/portal");
    expect(routeForNotification("SOMETHING_NEW", "STAFF")).toBe("/self-service");
  });
});
