import type { DesignKind } from "../designTypes";

/** A small working file that already uses our detail names. People change it, or give it to a designer. */
export function starterHtml(kind: DesignKind, holderType: string): string {
  const note = `<!--
  HOW TO USE THIS FILE
  1. Change the colours, sizes, words and places as you like.
  2. Words in double curly brackets are filled in for each person, for example {{fullName}}.
     The design screen shows every name you can use, with a Copy button.
  3. A picture name must be alone in its own box: {{photo}} {{logo}} {{qrCode}} {{barcode}} {{signature}}.
  4. Save this file and upload it on the design screen. Scripts and files from other websites are never used.
-->`;
  if (kind === "CERTIFICATE") return `<!DOCTYPE html>
<html lang="en">
<head>
<meta charset="utf-8">
<title>My certificate</title>
${note}
<style>
  body { margin: 0; font-family: Georgia, serif; color: #1e293b; }
  .page { position: relative; width: 1188px; height: 840px; box-sizing: border-box; background: #fffdf7; border: 8px solid #172554; text-align: center; }
  .page > * { position: absolute; }
  .logo { left: 550px; top: 50px; width: 72px; height: 80px; color: #172554; }
  .school { left: 100px; right: 100px; top: 145px; font-size: 34px; font-weight: 700; color: #172554; }
  .title { left: 100px; right: 100px; top: 205px; font-size: 54px; color: #a8792b; }
  .intro { left: 100px; right: 100px; top: 300px; font-size: 21px; }
  .name { left: 100px; right: 100px; top: 345px; font-size: 52px; font-weight: 700; color: #172554; }
  .words { left: 180px; right: 180px; top: 435px; font-size: 21px; line-height: 1.6; }
  .code { left: 80px; bottom: 60px; width: 110px; height: 110px; }
  .number { left: 215px; bottom: 85px; font-size: 16px; text-align: left; line-height: 1.6; }
  .sign { right: 90px; bottom: 110px; width: 240px; height: 60px; }
  .signname { right: 90px; bottom: 70px; width: 240px; border-top: 1px solid #1e293b; padding-top: 8px; font-size: 17px; }
</style>
</head>
<body>
  <div class="page" data-side="front">
    <div class="logo">{{logo}}</div>
    <div class="school">{{institutionName}}</div>
    <div class="title">{{certificateType}}</div>
    <div class="intro">This is to certify that</div>
    <div class="name">{{fullName}}</div>
    <div class="words">is a student of {{academicGroup}} at {{institutionName}}, with student code {{profileCode}}. This certificate is given at the student's request.</div>
    <div class="code">{{qrCode}}</div>
    <div class="number">No. {{certificateNumber}}<br>Issued on {{issueDate}}</div>
    <div class="sign">{{signature}}</div>
    <div class="signname">Principal</div>
  </div>
</body>
</html>
`;
  const staff = holderType === "STAFF";
  const rows = staff ? [["Post", "designation"], ["Department", "department"], ["Staff code", "profileCode"], ["Valid until", "expiryDate"]]
    : [["Class", "classSection"], ["Roll number", "rollNumber"], ["Student code", "profileCode"], ["Valid until", "expiryDate"]];
  return `<!DOCTYPE html>
<html lang="en">
<head>
<meta charset="utf-8">
<title>My ID card</title>
${note}
<style>
  body { margin: 0; font-family: Arial, sans-serif; color: #13233d; }
  .card { position: relative; width: 540px; height: 856px; background: #ffffff; border-radius: 30px; overflow: hidden; }
  .card > * { position: absolute; box-sizing: border-box; }
  .top { left: 0; top: 0; width: 540px; height: 170px; background: #0f3d66; }
  .logo { left: 34px; top: 34px; width: 92px; height: 102px; color: #ffffff; }
  .school { left: 146px; top: 34px; width: 364px; height: 102px; display: flex; align-items: center; color: #ffffff; font-size: 34px; font-weight: 700; line-height: 1.15; }
  .photo { left: 170px; top: 200px; width: 200px; height: 240px; border: 5px solid #e0a526; border-radius: 18px; }
  .name { left: 24px; top: 460px; width: 492px; text-align: center; font-size: 40px; font-weight: 700; }
  .rows { left: 40px; top: 535px; width: 280px; }
  .row { margin-bottom: 12px; font-size: 23px; }
  .row small { display: block; font-size: 15px; color: #4b5f78; }
  .code { right: 40px; top: 570px; width: 165px; height: 165px; }
  .foot { left: 0; bottom: 0; width: 540px; height: 46px; background: #e0a526; color: #13233d; font-size: 19px; font-weight: 700; display: flex; align-items: center; justify-content: center; }
</style>
</head>
<body>
  <div class="card" data-side="front">
    <div class="top"></div>
    <div class="logo">{{logo}}</div>
    <div class="school">{{institutionName}}</div>
    <div class="photo">{{photo}}</div>
    <div class="name">{{fullName}}</div>
    <div class="rows">
${rows.map(([label, key]) => `      <div class="row"><small>${label}</small>{{${key}}}</div>`).join("\n")}
    </div>
    <div class="code">{{qrCode}}</div>
    <div class="foot">${staff ? "STAFF" : "STUDENT"} IDENTITY CARD</div>
  </div>
</body>
</html>
`;
}
