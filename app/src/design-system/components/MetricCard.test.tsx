import { render, screen } from "@testing-library/react";
import { describe, expect, it } from "vitest";
import { MetricCard } from "./MetricCard";

describe("MetricCard", () => {
  it("does not synthesize a positive trend percentage when value is 0", () => {
    render(
      <MetricCard
        label="Past Due"
        value={0}
        note="Sent invoices beyond due date"
        mark="alert"
      />,
    );

    expect(screen.getByText("Past Due")).toBeInTheDocument();
    expect(screen.getByText("0")).toBeInTheDocument();
    expect(screen.getByText("Sent invoices beyond due date")).toBeInTheDocument();
    // Must NOT synthesize a fake 68% increase on 0 count
    expect(screen.queryByText(/68%/)).not.toBeInTheDocument();
    expect(screen.queryByText(/▲/)).not.toBeInTheDocument();
  });

  it("never draws a trend line when no real history is given", () => {
    const { container } = render(<MetricCard label="Open tickets" value={12} />);
    expect(container.querySelector(".kpi__sparkline-wrap")).not.toBeInTheDocument();
    expect(screen.queryByText(/%/)).not.toBeInTheDocument();
  });

  it("renders explicit trend when passed", () => {
    render(
      <MetricCard
        label="Revenue"
        value="₹1,00,000"
        trend={{ text: "12%", tone: "up" }}
      />,
    );

    expect(screen.getByText(/12%/)).toBeInTheDocument();
    expect(screen.getByText(/▲/)).toBeInTheDocument();
  });
});
