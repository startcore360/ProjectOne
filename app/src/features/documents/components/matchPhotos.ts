const plain = (text: string) => text.toUpperCase().replace(/[^A-Z0-9]/g, "");

/**
 * Finds the student of each photo by the student code in the file name: "INT-STU-0001.jpg" or "int_stu_0001.JPG".
 * Only a full match counts. Two files for one student, or no match, are given back: a wrong face on a card is worse than no face.
 */
export function matchPhotos<T extends { profileCode: string }>(files: File[], people: T[]): { pairs: { who: T; file: File }[]; unmatched: File[] } {
  const byCode = new Map<string, T[]>(), byFile = new Map<string, File[]>();
  for (const who of people) { const code = plain(who.profileCode); byCode.set(code, [...(byCode.get(code) ?? []), who]); }
  for (const file of files) { const code = plain(file.name.replace(/\.[^.]*$/, "")); byFile.set(code, [...(byFile.get(code) ?? []), file]); }
  const pairs: { who: T; file: File }[] = [], unmatched: File[] = [];
  for (const [code, same] of byFile) {
    const who = byCode.get(code);
    if (code && who?.length === 1 && same.length === 1) pairs.push({ who: who[0], file: same[0] }); else unmatched.push(...same);
  }
  return { pairs, unmatched };
}
