import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { institutionService, type SchoolClassItem, type SectionItem } from "../../api/institutionService";
import { ClassEditModal } from "./ClassEditModal";

const cls: SchoolClassItem = {
  classId: "c1",
  institutionId: "i1",
  className: "Grade 1",
  displayOrder: 3,
  studentLoginEnabled: false,
  status: "ACTIVE",
  rowVersion: 2,
};
const sec = (id: string, name: string, rowVersion = 1): SectionItem => ({
  sectionId: id,
  institutionId: "i1",
  academicSessionId: "y1",
  semesterId: null,
  classId: "c1",
  sectionName: name,
  status: "ACTIVE",
  capacity: 40,
  rowVersion,
});

const setup = (sections = [sec("s1", "A"), sec("s2", "B", 4)]) => {
  const onChanged = vi.fn().mockResolvedValue(undefined);
  const onClose = vi.fn();
  render(
    <ClassEditModal
      tenantId="t1"
      institutionId="i1"
      schoolClass={cls}
      sections={sections}
      academicSessionId="y1"
      onClose={onClose}
      onChanged={onChanged}
    />,
  );
  return { onChanged, onClose };
};

describe("ClassEditModal", () => {
  beforeEach(() => vi.restoreAllMocks());

  it("saves only the section that changed, keeping the class order", async () => {
    const updateClass = vi.spyOn(institutionService, "updateSchoolClass").mockResolvedValue(cls);
    const updateSection = vi.spyOn(institutionService, "updateSection").mockResolvedValue(sec("s2", "C"));
    const { onClose } = setup();
    fireEvent.change(screen.getByLabelText(/^Section B name/), { target: { value: "C" } });
    fireEvent.change(screen.getByLabelText("Students in section B"), { target: { value: "35" } });
    fireEvent.click(screen.getByRole("button", { name: "Save changes" }));
    expect(screen.getByText("Rename section B to C.")).toBeInTheDocument();
    expect(updateSection).not.toHaveBeenCalled();
    fireEvent.click(screen.getByRole("button", { name: "Yes, save" }));
    await waitFor(() => expect(onClose).toHaveBeenCalled());
    expect(updateClass).not.toHaveBeenCalled();
    expect(updateSection).toHaveBeenCalledTimes(1);
    expect(updateSection).toHaveBeenCalledWith("t1", "i1", "s2", 4, {
      sectionName: "C",
      classId: "c1",
      academicSessionId: "y1",
      semesterId: null,
      capacity: 35,
    });
  });

  it("refuses two sections with the same name", async () => {
    const updateSection = vi.spyOn(institutionService, "updateSection");
    setup();
    fireEvent.change(screen.getByLabelText(/^Section B name/), { target: { value: "a" } });
    fireEvent.click(screen.getByRole("button", { name: "Save changes" }));
    expect(await screen.findByText(/same name/)).toBeInTheDocument();
    expect(updateSection).not.toHaveBeenCalled();
  });

  it("asks before archiving a section, and does nothing on No", async () => {
    const archive = vi.spyOn(institutionService, "archiveSection").mockResolvedValue(undefined as never);
    const { onChanged } = setup();
    fireEvent.click(screen.getByRole("button", { name: "Archive section B" }));
    expect(screen.getByText(/Archive section B of Grade 1\?/)).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "No, keep it" }));
    expect(archive).not.toHaveBeenCalled();

    fireEvent.click(screen.getByRole("button", { name: "Archive section B" }));
    fireEvent.click(screen.getByRole("button", { name: "Yes, archive" }));
    await waitFor(() => expect(archive).toHaveBeenCalledWith("t1", "i1", "s2", 4));
    expect(onChanged).toHaveBeenCalled();
  });

  it("keeps the typed value and shows the server's reason when a save fails", async () => {
    vi.spyOn(institutionService, "updateSection").mockRejectedValue({
      isAxiosError: true,
      response: { status: 404, data: { code: "REFERENCE_NOT_FOUND", message: "This academic year does not belong to this institution. Choose another academic year." } },
    });
    const { onClose } = setup();
    fireEvent.change(screen.getByLabelText("Students in section B"), { target: { value: "35" } });
    fireEvent.click(screen.getByRole("button", { name: "Save changes" }));
    fireEvent.click(screen.getByRole("button", { name: "Yes, save" }));
    expect(await screen.findByText(/does not belong to this institution/)).toBeInTheDocument();
    expect(screen.getByLabelText("Students in section B")).toHaveValue(35);
    expect(onClose).not.toHaveBeenCalled();
  });

  it("asks first, then adds the next letter as a new section", async () => {
    const create = vi.spyOn(institutionService, "createSection").mockResolvedValue(sec("s3", "C"));
    setup();
    fireEvent.click(screen.getByRole("button", { name: "Add a section" }));
    expect(screen.getByText(/Add section C to Grade 1\?/)).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "No, go back" }));
    expect(create).not.toHaveBeenCalled();
    fireEvent.click(screen.getByRole("button", { name: "Add a section" }));
    fireEvent.click(screen.getByRole("button", { name: "Yes, add" }));
    await waitFor(() =>
      expect(create).toHaveBeenCalledWith("t1", "i1", {
        academicSessionId: "y1",
        classId: "c1",
        sectionName: "C",
        capacity: 40,
      }),
    );
  });
});
