import { useState } from "react";
import { act, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import ConfirmDialog from "./ConfirmDialog";
import DateField from "./DateField";
import Drawer from "./Drawer";
import FormModal from "./FormModal";
import Modal from "./Modal";
import MultiSelectField from "./MultiSelectField";
import Notice from "./Notice";
import SelectField from "./SelectField";
import TextField from "./TextField";
import ToastHost from "./ToastHost";
import { toast, toastRegistry } from "./toastRegistry";

const ASK = "Close without saving?";
const pressEscape = (el: Element = document.activeElement ?? document.body) => fireEvent.keyDown(el, { key: "Escape" });
const backdrop = () => document.querySelector(".app-modal-backdrop") as HTMLElement;

function NameForm({ onClose, start = "", children }: { onClose: () => void; start?: string; children?: React.ReactNode }) {
  const [name, setName] = useState(start);
  return (
    <Modal isOpen onClose={onClose} title="Add a class">
      <TextField id="name" label="Name" value={name} onChange={(event) => setName(event.target.value)} />
      <button type="button" onClick={() => setName("Loaded")}>Load</button>
      {children}
    </Modal>
  );
}

afterEach(() => act(() => toastRegistry.clear()));

describe("closing a dialog with typed text", () => {
  it("does not ask on an untouched form", () => {
    const onClose = vi.fn();
    render(<NameForm onClose={onClose} start="Class 5" />);
    fireEvent.click(screen.getByRole("button", { name: "Close" }));
    expect(onClose).toHaveBeenCalledOnce();
    expect(screen.queryByText(ASK)).toBeNull();
  });

  it.each([
    ["the X button", () => fireEvent.click(screen.getByRole("button", { name: "Close" }))],
    ["a click outside", () => fireEvent.mouseDown(backdrop())],
    ["Escape", () => pressEscape()],
  ])("asks first on %s, and keeps the text", (_, close) => {
    const onClose = vi.fn();
    render(<NameForm onClose={onClose} />);
    fireEvent.change(screen.getByLabelText(/Name/), { target: { value: "Class 6" } });
    close();
    expect(onClose).not.toHaveBeenCalled();
    fireEvent.click(screen.getByRole("button", { name: "Keep editing" }));
    expect(screen.queryByText(ASK)).toBeNull();
    expect(screen.getByLabelText(/Name/)).toHaveValue("Class 6");
    close();
    fireEvent.click(screen.getByRole("button", { name: "Close without saving" }));
    expect(onClose).toHaveBeenCalledOnce();
  });

  it("does not ask when the text is put back, or when the page filled the field itself", () => {
    const onClose = vi.fn();
    render(<NameForm onClose={onClose} start="A" />);
    const name = screen.getByLabelText(/Name/);
    fireEvent.change(name, { target: { value: "B" } });
    fireEvent.change(name, { target: { value: "A" } });
    pressEscape();
    expect(onClose).toHaveBeenCalledTimes(1);
    fireEvent.pointerDown(screen.getByRole("button", { name: "Load" }));
    fireEvent.click(screen.getByRole("button", { name: "Load" }));
    pressEscape();
    expect(onClose).toHaveBeenCalledTimes(2);
  });

  it("does not ask after a save: a success message, or a result screen without fields", () => {
    const onClose = vi.fn();
    const { unmount } = render(<NameForm onClose={onClose} />);
    fireEvent.change(screen.getByLabelText(/Name/), { target: { value: "Class 6" } });
    act(() => { toast.success("Saved"); });
    pressEscape();
    expect(onClose).toHaveBeenCalledOnce();
    unmount();

    function Result() {
      const [done, setDone] = useState(false);
      return (
        <Modal isOpen onClose={onClose} title="Add">
          {done ? <p>Password: shown once</p> : <><input aria-label="Name" /><button type="button" onClick={() => setDone(true)}>Save</button></>}
        </Modal>
      );
    }
    render(<Result />);
    fireEvent.change(screen.getByLabelText("Name"), { target: { value: "x" } });
    fireEvent.click(screen.getByRole("button", { name: "Save" }));
    pressEscape();
    expect(onClose).toHaveBeenCalledTimes(2);
  });

  it("asks when an earlier step holds typed text, but not for a search box", () => {
    const onClose = vi.fn();
    function Steps() {
      const [step, setStep] = useState(1);
      return (
        <Modal isOpen onClose={onClose} title="Steps">
          <input type="search" aria-label="Find" />
          {step === 1 ? <input key="a" aria-label="First" /> : <input key="b" aria-label="Second" />}
          <button type="button" onClick={() => setStep(2)}>Next</button>
        </Modal>
      );
    }
    render(<Steps />);
    fireEvent.change(screen.getByLabelText("Find"), { target: { value: "abc" } });
    pressEscape();
    expect(onClose).toHaveBeenCalledOnce();
    fireEvent.change(screen.getByLabelText("First"), { target: { value: "abc" } });
    fireEvent.click(screen.getByRole("button", { name: "Next" }));
    pressEscape();
    expect(screen.getByText(ASK)).toBeInTheDocument();
    expect(onClose).toHaveBeenCalledOnce();
  });

  it("notices a choice made in our own multi-select and date pickers, and works in a Drawer", () => {
    const onClose = vi.fn();
    function Form() {
      const [picked, setPicked] = useState<string[]>([]);
      return (
        <Drawer isOpen onClose={onClose} title="Classes">
          <MultiSelectField id="m" label="Classes" options={[{ value: "1", label: "One" }]} selected={picked} onChange={setPicked} />
        </Drawer>
      );
    }
    const { unmount } = render(<Form />);
    fireEvent.click(screen.getByRole("combobox"));
    fireEvent.click(screen.getByRole("option", { name: "One" }));
    pressEscape(screen.getByRole("combobox"));
    fireEvent.click(screen.getByRole("button", { name: "Close" }));
    expect(screen.getByText(ASK)).toBeInTheDocument();
    unmount();

    function DateForm() {
      const [day, setDay] = useState("2026-12-05");
      return <Modal isOpen onClose={onClose} title="Day"><DateField id="d" label="Day" value={day} onChange={(event) => setDay(event.target.value)} /></Modal>;
    }
    render(<DateForm />);
    fireEvent.click(screen.getByRole("button", { name: "Choose date" }));
    fireEvent.click(document.querySelector('[data-day="2026-12-09"]') as HTMLElement);
    fireEvent.click(screen.getAllByRole("button", { name: "Close" })[0]);
    expect(screen.getByText(ASK)).toBeInTheDocument();
    expect(onClose).not.toHaveBeenCalled();
  });

  it("lets the caller decide with unsavedChanges", () => {
    const onClose = vi.fn();
    render(<Modal isOpen onClose={onClose} title="Review" unsavedChanges><p>All ready</p></Modal>);
    pressEscape();
    expect(onClose).not.toHaveBeenCalled();
    expect(screen.getByText(ASK)).toBeInTheDocument();
  });

  it("Cancel in a FormModal closes at once, and nothing closes it while saving", async () => {
    const onClose = vi.fn();
    let finish: () => void = () => undefined;
    const save = () => new Promise<void>((resolve) => { finish = resolve; });
    render(<FormModal isOpen onClose={onClose} title="Edit" description="Saves." onSubmit={save}><input aria-label="Name" /></FormModal>);
    fireEvent.change(screen.getByLabelText("Name"), { target: { value: "x" } });
    fireEvent.click(screen.getByRole("button", { name: "Cancel" }));
    expect(onClose).toHaveBeenCalledOnce();
    fireEvent.click(screen.getByRole("button", { name: "Save" }));
    pressEscape();
    fireEvent.mouseDown(backdrop());
    expect(screen.queryByText(ASK)).toBeNull();
    expect(screen.getByRole("button", { name: "Close" })).toBeDisabled();
    await act(async () => { finish(); });
    expect(onClose).toHaveBeenCalledOnce();
  });
});

describe("keyboard", () => {
  it("Escape closes only the top dialog", () => {
    const outer = vi.fn();
    const inner = vi.fn();
    function Two() {
      const [open, setOpen] = useState(false);
      return (
        <>
          <Modal isOpen onClose={outer} title="Outer"><button type="button" onClick={() => setOpen(true)}>Delete</button></Modal>
          <ConfirmDialog isOpen={open} onClose={() => { inner(); setOpen(false); }} onConfirm={() => undefined} title="Delete it?" message="Gone for good." />
        </>
      );
    }
    render(<Two />);
    fireEvent.click(screen.getByRole("button", { name: "Delete" }));
    pressEscape();
    expect(inner).toHaveBeenCalledOnce();
    expect(outer).not.toHaveBeenCalled();
    pressEscape();
    expect(outer).toHaveBeenCalledOnce();
  });

  it("a busy confirm cannot be closed", () => {
    const onClose = vi.fn();
    render(<ConfirmDialog isOpen busy onClose={onClose} onConfirm={() => undefined} title="Delete it?" message="Gone." />);
    pressEscape();
    fireEvent.mouseDown(backdrop());
    fireEvent.click(screen.getByRole("button", { name: "Close" }));
    expect(onClose).not.toHaveBeenCalled();
  });

  describe("on a phone", () => {
    beforeEach(() => {
      vi.stubGlobal("matchMedia", (query: string) => ({ matches: query.includes("640px") || query === "(pointer: coarse)", addEventListener: vi.fn(), removeEventListener: vi.fn() }));
    });
    afterEach(() => vi.unstubAllGlobals());

    it("Escape on an open list closes the list, not the dialog; a picked value then asks", () => {
      const onClose = vi.fn();
      function Form() {
        const [role, setRole] = useState("");
        return <Modal isOpen onClose={onClose} title="User"><SelectField id="r" label="Role" value={role} onChange={(event) => setRole(event.target.value)} options={[{ value: "", label: "Choose" }, { value: "T", label: "Teacher" }]} /></Modal>;
      }
      render(<Form />);
      const button = document.getElementById("r") as HTMLButtonElement;
      fireEvent.click(button);
      pressEscape(button);
      expect(screen.queryByRole("listbox")).toBeNull();
      expect(onClose).not.toHaveBeenCalled();
      fireEvent.click(button);
      fireEvent.click(screen.getByRole("option", { name: "Teacher" }));
      pressEscape(button);
      expect(screen.getByText(ASK)).toBeInTheDocument();
    });
  });

  it("starts on the first field, or on Cancel when there is none, and respects autoFocus", () => {
    const { unmount } = render(<NameForm onClose={vi.fn()} />);
    expect(screen.getByLabelText(/Name/)).toHaveFocus();
    unmount();
    const confirm = render(<ConfirmDialog isOpen onClose={vi.fn()} onConfirm={vi.fn()} title="Sure?" message="Yes?" />);
    expect(screen.getByRole("button", { name: "Cancel" })).toHaveFocus();
    confirm.unmount();
    render(<Modal isOpen onClose={vi.fn()} title="T"><input aria-label="One" /><input aria-label="Two" autoFocus /></Modal>);
    expect(screen.getByLabelText("Two")).toHaveFocus();
  });

  it("Tab can pass a closed More details and does not jump back to the start", () => {
    render(
      <Modal isOpen onClose={vi.fn()} title="Add">
        <input aria-label="Name" />
        <details><summary>More details</summary><input aria-label="Hidden" /></details>
      </Modal>,
    );
    const summary = screen.getByText("More details");
    summary.tabIndex = 0;
    summary.focus();
    fireEvent.keyDown(summary, { key: "Tab" });
    expect(screen.getByRole("button", { name: "Close" })).toHaveFocus();
    fireEvent.keyDown(document.activeElement as Element, { key: "Tab", shiftKey: true });
    expect(summary).toHaveFocus();
  });
});

describe("errors inside a dialog", () => {
  it("keeps a danger notice in the window instead of a vanishing toast; success still pops up", async () => {
    render(
      <>
        <ToastHost />
        <Modal isOpen onClose={vi.fn()} title="Add"><Notice tone="danger">That code is taken.</Notice><Notice tone="success">Saved.</Notice></Modal>
      </>,
    );
    expect(screen.getByRole("dialog")).toHaveTextContent("That code is taken.");
    await waitFor(() => expect(screen.getByTestId("toast-host")).toHaveTextContent("Saved."));
    expect(screen.getByTestId("toast-host")).not.toHaveTextContent("That code is taken.");
  });
});
