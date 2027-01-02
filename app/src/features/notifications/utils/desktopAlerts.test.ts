import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { desktopAlertState, disableDesktopAlerts, showDesktopAlert } from "./desktopAlerts";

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

  it("shows an alert only when the tab is in the background, and reports the click", () => {
    const created = fakeNotification("granted");
    const onOpen = vi.fn();
    vi.spyOn(document, "hasFocus").mockReturnValue(true);
    expect(showDesktopAlert({ notificationId: "n1", title: "Fee due" }, onOpen)).toBe(false);
    vi.spyOn(document, "hasFocus").mockReturnValue(false);
    expect(showDesktopAlert({ notificationId: "n1", title: "Fee overdue", body: "Pay now", entityType: "STUDENT_INSTALLMENT" }, onOpen)).toBe(true);
    expect(created[0].title).toBe("Fee overdue");
    created[0].onclick?.();
    expect(onOpen).toHaveBeenCalledOnce();
  });

  it("never shows an alert when switched off or without a title", () => {
    fakeNotification("granted");
    vi.spyOn(document, "hasFocus").mockReturnValue(false);
    disableDesktopAlerts();
    expect(showDesktopAlert({ title: "x" }, vi.fn())).toBe(false);
    localStorage.clear();
    expect(showDesktopAlert({}, vi.fn())).toBe(false);
  });

  it("is not offered on phones, where a page cannot show alerts", () => {
    fakeNotification("granted");
    vi.spyOn(navigator, "userAgent", "get").mockReturnValue("Mozilla/5.0 (Linux; Android 15) Chrome/140 Mobile");
    expect(desktopAlertState()).toBe("unsupported");
    vi.restoreAllMocks();
  });
});
