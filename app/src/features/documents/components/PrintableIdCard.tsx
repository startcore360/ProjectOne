type PrintableIdCardProps = {
  svg: string;
  title?: string;
};

export default function PrintableIdCard({ svg, title = "Printable identity card" }: PrintableIdCardProps) {
  return (
    <section className="rounded-xl border border-[var(--color-border-divider)] bg-[var(--color-bg-surface)] p-3">
      <h3 className="mb-2 text-sm font-semibold text-[var(--color-text)]">{title}</h3>
      <iframe
        title={title}
        srcDoc={svg}
        sandbox=""
        className="h-[440px] w-full rounded-lg border border-[var(--color-border-divider)] bg-[var(--color-print-paper)]"
      />
      <p className="mt-2 text-xs text-[var(--color-text-muted)]">The card preview is rendered in a sandboxed frame. Use the print control on the page to print the verified SVG.</p>
    </section>
  );
}
