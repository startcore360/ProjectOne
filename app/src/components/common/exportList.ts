/** Export a list a person can read: only the named columns, never internal ids. */
export type ExportColumn<T> = [(row: T) => unknown, string];

const escapeHtml = (value: unknown) => String(value ?? "").replaceAll("&", "&amp;").replaceAll("<", "&lt;");

export function downloadCsv<T>(fileName: string, columns: ExportColumn<T>[], rows: T[]) {
  const cell = (value: unknown) => `"${String(value ?? "").replaceAll('"', '""')}"`;
  const csv = [columns.map(([, title]) => title).join(","), ...rows.map((row) => columns.map(([read]) => cell(read(row))).join(","))].join("\r\n");
  const url = URL.createObjectURL(new Blob(["﻿" + csv], { type: "text/csv;charset=utf-8" }));
  const link = document.createElement("a");
  link.href = url;
  link.download = `${fileName}.csv`;
  link.click();
  URL.revokeObjectURL(url);
}

/** Opens a clean printable list; the browser's print window saves it as a PDF. False when pop-ups are blocked. */
export function printAsPdf<T>(title: string, columns: ExportColumn<T>[], rows: T[]) {
  const view = window.open("", "_blank");
  if (!view) return false;
  const head = columns.map(([, name]) => `<th>${name}</th>`).join("");
  const body = rows.map((row) => `<tr>${columns.map(([read]) => `<td>${escapeHtml(read(row))}</td>`).join("")}</tr>`).join("");
  view.document.write(`<!doctype html><title>${title}</title><style>body{font:11pt sans-serif;margin:12mm}table{width:100%;border-collapse:collapse}th,td{border:1px solid #444;padding:5px;text-align:left}</style><h1>${title}</h1><table><thead><tr>${head}</tr></thead><tbody>${body}</tbody></table>`);
  view.document.close();
  view.focus();
  view.print();
  return true;
}
