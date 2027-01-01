/// <reference types="node" />
import { describe, expect, it } from "vitest";
import { readdirSync, readFileSync, statSync } from "node:fs";
import { join, resolve } from "node:path";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { useReasonDialog } from "../components/ReasonDialog";

const SRC = resolve(process.cwd(), "src");

function sourceFiles(dir: string, found: string[] = []): string[] {
  for (const name of readdirSync(dir)) {
    const path = join(dir, name);
    if (statSync(path).isDirectory()) { if (name !== "node_modules" && name !== "__tests__") sourceFiles(path, found); continue; }
    if (/\.tsx?$/.test(name) && !/\.test\./.test(name)) found.push(path);
  }
  return found;
}

/** The opening tag text of every <Modal ...> in a file, found by balancing braces and quotes. */
function modalTags(source: string): Array<{ tag: string; line: number }> {
  const tags: Array<{ tag: string; line: number }> = [];
  for (const match of source.matchAll(/<Modal\b/g)) {
    let depth = 0;
    let quote: string | null = null;
    let end = match.index! + match[0].length;
    for (; end < source.length; end++) {
      const c = source[end];
      if (quote) { if (c === quote && source[end - 1] !== "\\") quote = null; }
      else if (c === '"' || c === "'" || c === "`") quote = c;
      else if (c === "{") depth++;
      else if (c === "}") depth--;
      else if (c === ">" && depth === 0) break;
    }
    tags.push({ tag: source.slice(match.index!, end), line: source.slice(0, match.index).split("\n").length });
  }
  return tags;
}

describe("admin UI consistency", () => {
  it("pressing a button never cancels the translate that centres it, so the click is not lost", () => {
    const css = readFileSync(join(SRC, "design-system", "components.css"), "utf8");
    const rule = /\nbutton:not\(:disabled\):active,[^{]*\{([^}]*)\}/.exec(css.replace(/\r/g, ""))?.[1].replace(/\/\*[\s\S]*?\*\//g, "");
    expect(rule).toContain("scale: 0.975");
    expect(rule).not.toMatch(/(^|[\s;])transform\s*:/);
  });

  it("every modal has a description under its heading, like a page title does", () => {
    const missing: string[] = [];
    for (const file of sourceFiles(SRC)) {
      for (const { tag, line } of modalTags(readFileSync(file, "utf8"))) {
        if (!/\bdescription=/.test(tag)) missing.push(`${file.replace(SRC, "src")}:${line}`);
      }
    }
    expect(missing).toEqual([]);
  });

  it("no screen uses the browser's own prompt, confirm or alert boxes", () => {
    const offenders: string[] = [];
    for (const file of sourceFiles(SRC)) {
      if (/window\.(prompt|confirm|alert)\(/.test(readFileSync(file, "utf8"))) offenders.push(file.replace(SRC, "src"));
    }
    expect(offenders).toEqual([]);
  });
});

describe("useReasonDialog", () => {
  function Demo({ onAnswer }: { onAnswer: (value: string | null) => void }) {
    const { ask, dialog } = useReasonDialog();
    return (
      <>
        <button onClick={async () => onAnswer(await ask({ title: "Reject this request", description: "The reason is recorded.", label: "Reason for rejecting", confirmLabel: "Reject" }))}>open</button>
        {dialog}
      </>
    );
  }

  it("shows the title and its description, and answers with the trimmed reason", async () => {
    let answer: string | null | undefined;
    render(<Demo onAnswer={(value) => { answer = value; }} />);
    fireEvent.click(screen.getByText("open"));
    expect(await screen.findByRole("heading", { name: "Reject this request" })).toBeInTheDocument();
    expect(screen.getByText("The reason is recorded.")).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Reject" })).toBeDisabled();
    fireEvent.change(screen.getByLabelText(/Reason for rejecting/), { target: { value: "  Not enough detail  " } });
    fireEvent.click(screen.getByRole("button", { name: "Reject" }));
    await waitFor(() => expect(answer).toBe("Not enough detail"));
    expect(screen.queryByRole("dialog")).not.toBeInTheDocument();
  });

  it("answers null when cancelled", async () => {
    let answer: string | null | undefined;
    render(<Demo onAnswer={(value) => { answer = value; }} />);
    fireEvent.click(screen.getByText("open"));
    fireEvent.click(await screen.findByRole("button", { name: "Cancel" }));
    await waitFor(() => expect(answer).toBeNull());
  });
});
