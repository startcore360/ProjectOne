/** EX-06: the checks that need two fields, said next to the field that is wrong. The server checks them again. */
export function checkPaper(values: {
  startTime: string;
  endTime: string;
  maxMarks: string;
  passMarks: string;
}): { field: string; message: string } | null {
  if (values.startTime && values.endTime && values.endTime <= values.startTime)
    return { field: "endTime", message: "The end time must be after the start time." };
  if (!(Number(values.maxMarks) > 0))
    return { field: "maxMarks", message: "Maximum marks must be more than 0." };
  if (values.passMarks.trim() === "" || Number(values.passMarks) < 0)
    return { field: "passMarks", message: "Pass marks must be 0 or more." };
  if (Number(values.passMarks) > Number(values.maxMarks))
    return { field: "passMarks", message: "Pass marks cannot be more than the maximum marks." };
  return null;
}
