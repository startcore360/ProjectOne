type PrintableIdCardProps = {
  svg: string;
  title?: string;
};

export default function PrintableIdCard({ svg, title = "Printable identity card" }: PrintableIdCardProps) {
  return (
    <section className="rounded-xl border border-[#e2e8f0] bg-[#ffffff] p-3">
      <h3 className="mb-2 text-sm font-semibold text-[#1e293b]">{title}</h3>
      <iframe
        title={title}
        srcDoc={svg}
        sandbox=""
        className="h-[440px] w-full rounded-lg border border-[#f1f5f9] bg-[#f8fafc]"
      />
      <p className="mt-2 text-xs text-[#64748b]">The card preview is rendered in a sandboxed frame. Use the print control on the page to print the verified SVG.</p>
    </section>
  );
}
