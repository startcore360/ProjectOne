import { useState } from "react";
import { Button, Notice } from "../../../../design-system/components";
import type { DesignField, DesignKind } from "../designTypes";
import { PICTURE_NAMES } from "./imported";
import { starterHtml } from "./starterHtml";

type Props = { kind: DesignKind; holderType: string; fields: DesignField[]; busy: string; onFile: (file: File) => void };

/** The details a person can put into their own HTML file, with a copy button each, a starter file and the upload. */
export default function HtmlImport({ kind, holderType, fields, busy, onFile }: Props) {
  const [copied, setCopied] = useState("");
  const thing = kind === "ID_CARD" ? "card" : "certificate";
  const pictures = PICTURE_NAMES.map((entry) => ({ key: entry.key as string, label: entry.label, personal: false, sample: entry.key === "photo" ? "From the person's profile" : entry.key === "logo" ? "Your school's logo" : "" }));
  const copy = async (text: string, what: string) => {
    try { await navigator.clipboard.writeText(text); setCopied(what); }
    catch { setCopied("failed"); }
  };
  const download = () => {
    const address = URL.createObjectURL(new Blob([starterHtml(kind, holderType)], { type: "text/html" }));
    const link = document.createElement("a");
    link.href = address; link.download = `${thing}-starter.html`; link.click();
    window.setTimeout(() => URL.revokeObjectURL(address), 60_000);
  };
  const row = (field: { key: string; label: string; personal: boolean; sample?: string }) => (
    <li key={field.key}>
      <span className="studio-details__what"><strong>{field.label}</strong>{field.personal && <em>Private</em>}<small>{field.sample}</small></span>
      <code>{`{{${field.key}}}`}</code>
      <Button size="sm" variant="tertiary" aria-label={`Copy ${field.label}`} onClick={() => void copy(`{{${field.key}}}`, field.key)}>{copied === field.key ? "Copied" : "Copy"}</Button>
    </li>
  );
  return (
    <div className="studio-import">
      <ol className="studio-how">
        <li><strong>Design your {thing} in HTML</strong>, or change our starter file.</li>
        <li><strong>Put these names</strong> where the details should go. They are filled in for each person.</li>
        <li><strong>Upload the file.</strong> We check that it is safe. Then you can change everything on the screen.</li>
      </ol>
      <div className="studio-actions">
        <Button variant="secondary" onClick={download}>Download a starter file</Button>
        <div className="studio-upload">
          <label className="eds-button eds-button--primary" htmlFor="studio-html" aria-disabled={Boolean(busy)}>{busy || "Upload my HTML"}</label>
          <input id="studio-html" type="file" accept=".html,.htm,text/html" disabled={Boolean(busy)} onChange={(event) => {
            const file = event.target.files?.[0]; event.target.value = "";
            if (file) onFile(file);
          }} />
        </div>
        <span className="eds-field__hint">HTML file, up to 3 MB</span>
      </div>
      <div className="studio-details__head"><h4>Details you can use</h4>
        <Button size="sm" variant="secondary" onClick={() => void copy([...fields, ...pictures].map((field) => `${field.label}: {{${field.key}}}`).join("\n"), "all")}>{copied === "all" ? "Copied" : "Copy all"}</Button></div>
      <p className="visually-hidden" role="status">{copied && copied !== "failed" ? "Copied" : ""}</p>
      {copied === "failed" && <Notice tone="warning">Your browser did not allow copying. Select the name and press Ctrl + C.</Notice>}
      <ul className="studio-details">{[...fields.map(row), ...pictures.map(row)]}</ul>
      <p className="eds-field__hint">A picture name must be alone in its own box. Private details can be read by anyone who sees the {thing}. Scripts and files from other websites are never used.</p>
    </div>
  );
}
