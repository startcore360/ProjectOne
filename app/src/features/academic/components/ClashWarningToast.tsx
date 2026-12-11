import { Notice } from "../../../design-system/components";

type Props = { message: string; onDismiss?: () => void };

/** Inline warning shown when a timetable change clashes with another one. */
export default function ClashWarningToast({ message, onDismiss }: Props) {
  if (!message) return null;
  return (
    <Notice tone="danger" inline onDismiss={onDismiss}>
      {message}
    </Notice>
  );
}
