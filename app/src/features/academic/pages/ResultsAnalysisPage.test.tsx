import { configureStore } from "@reduxjs/toolkit";
import { fireEvent, render, screen } from "@testing-library/react";
import { Provider } from "react-redux";
import { beforeEach, describe, expect, it, vi } from "vitest";
import authReducer from "../../../store/slices/authSlice";
import ResultsAnalysisPage, { type ResultAnalysis } from "./ResultsAnalysisPage";

const get = vi.hoisted(() => vi.fn());
vi.mock("../../../services/axios", () => ({ default: { get } }));
vi.mock("../../../hooks", () => ({
  useInstitutions: () => ({
    institutions: [{ institutionId: "i1", institutionName: "North School" }],
    loading: false,
    error: null,
    reload: vi.fn(),
  }),
}));

const figures = {
  students: 2,
  absent: 1,
  passPercent: 50,
  average: 45,
  highest: 70,
  lowest: 20,
  grades: [{ grade: "A", students: 1 }],
};
const answer: ResultAnalysis = {
  exams: [{ examCycleId: "c1", examName: "Half yearly" }],
  examCycleId: "c1",
  limited: true,
  classOptions: [
    { sectionId: "a", classLabel: "Class 8 A", published: true },
    { sectionId: "b", classLabel: "Class 8 B", published: false },
  ],
  summary: figures,
  subjects: [{ ...figures, subjectId: "s1", subjectName: "Maths" }],
  classes: [{ ...figures, sectionId: "a", classLabel: "Class 8 A" }],
};

function show() {
  const store = configureStore({
    reducer: { auth: authReducer },
    preloadedState: {
      auth: { ...authReducer(undefined, { type: "init" }), user: { tenantId: "t1" } as never },
    },
  });
  return render(
    <Provider store={store}>
      <ResultsAnalysisPage />
    </Provider>,
  );
}

describe("ResultsAnalysisPage", () => {
  beforeEach(() => vi.clearAllMocks());

  it("shows the figures with bars and says when a class has no published results", async () => {
    get.mockImplementation((_url: string, options: { params: { sectionId?: string } }) =>
      Promise.resolve({
        data:
          options.params.sectionId === "b"
            ? { ...answer, summary: null, subjects: [], classes: [] }
            : answer,
      }),
    );
    show();
    expect(await screen.findByRole("heading", { name: "By subject" })).toBeInTheDocument();
    expect(screen.getByRole("progressbar", { name: "Maths average" })).toHaveAttribute(
      "value",
      "45",
    );
    expect(screen.getByText(/only the classes and subjects you handle/)).toBeInTheDocument();
    expect(get).toHaveBeenCalledWith("/api/tenants/t1/results/analysis", {
      params: { institutionId: "i1", examCycleId: undefined, sectionId: undefined },
    });
    fireEvent.change(screen.getByLabelText("Class"), { target: { value: "b" } });
    expect(await screen.findByText("No published results for Class 8 B yet")).toBeInTheDocument();
  });

  it("has a clear empty state before anything is published", async () => {
    get.mockResolvedValue({
      data: {
        ...answer,
        exams: [],
        examCycleId: null,
        classOptions: [],
        summary: null,
        subjects: [],
        classes: [],
      },
    });
    show();
    expect(await screen.findByText("No published results yet")).toBeInTheDocument();
  });

  it("offers a retry after a failure but not when access is refused", async () => {
    get
      .mockRejectedValueOnce({ response: { status: 500 } })
      .mockRejectedValueOnce({ response: { status: 403 } });
    show();
    fireEvent.click(await screen.findByRole("button", { name: "Try again" }));
    expect(await screen.findByText("No access")).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Try again" })).not.toBeInTheDocument();
  });
});
