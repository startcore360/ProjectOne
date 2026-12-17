import { render, screen } from "@testing-library/react";
import { configureStore } from "@reduxjs/toolkit";
import { Provider } from "react-redux";
import { MemoryRouter } from "react-router-dom";
import { describe, expect, it } from "vitest";
import notificationsReducer, { initialNotificationsState } from "../../../store/slices/notificationsSlice";
import { GenericWorkspace } from "./GenericWorkspace";

function renderFallback(props: { userType: string; roleName?: string | null }, pendingApprovalCount = 0) {
  const store = configureStore({
    reducer: { notifications: notificationsReducer },
    preloadedState: { notifications: { ...initialNotificationsState, pendingApprovalCount } },
  });
  return render(
    <Provider store={store}>
      <MemoryRouter>
        <GenericWorkspace name="Asha" userType={props.userType} roleName={props.roleName} />
      </MemoryRouter>
    </Provider>,
  );
}

describe("GenericWorkspace fallback", () => {
  it("gives a staff member with no mapped role the common tasks instead of an empty shell", () => {
    renderFallback({ userType: "STAFF", roleName: "Exam Coordinator" });
    expect(screen.getByText(/signed in as Exam Coordinator/i)).toBeInTheDocument();
    expect(screen.getByText("Notices").closest("a")).toHaveAttribute("href", "/notices");
    expect(screen.getByText("Leave and requests").closest("a")).toHaveAttribute("href", "/self-service");
    expect(screen.getByText("My profile").closest("a")).toHaveAttribute("href", "/profile");
    // No role dashboard, but it is not the dead "workspace is ready" shell.
    expect(screen.queryByText("Your workspace is ready")).not.toBeInTheDocument();
  });

  it("explains a missing active role when roleName is null", () => {
    renderFallback({ userType: "STAFF", roleName: null });
    expect(screen.getByText(/No active role is set for you yet/i)).toBeInTheDocument();
  });

  it("shows the approval inbox only when approvals are pending", () => {
    renderFallback({ userType: "STAFF", roleName: null }, 3);
    const inbox = screen.getByText("Approval inbox").closest("a");
    expect(inbox).toHaveAttribute("href", "/approvals");
    expect(screen.getByText(/3 requests are waiting/i)).toBeInTheDocument();
  });

  it("hides the approval inbox when nothing is pending", () => {
    renderFallback({ userType: "STAFF", roleName: null }, 0);
    expect(screen.queryByText("Approval inbox")).not.toBeInTheDocument();
  });

  it("keeps the original empty-state card for an applicant", () => {
    renderFallback({ userType: "APPLICANT", roleName: null });
    expect(screen.getByText("Your workspace is ready")).toBeInTheDocument();
  });
});
