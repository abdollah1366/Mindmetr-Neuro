"use strict";

const login = document.querySelector("#login");
const workspace = document.querySelector("#workspace");
const draft = document.querySelector("#draft");
const revisions = document.querySelector("#revisions");
const status = document.querySelector("#status");
const kinds = ["module", "chapter", "lesson", "quiz", "flashcard", "case", "checklist", "reference", "faq", "assessment"];
let authorization;
let role;

for (const kind of kinds) draft.elements.kind.add(new Option(kind, kind));
for (const [id, label] of Object.entries({
    family: "بیماران و خانواده‌ها", nursing: "پرستاری", intern: "کارورزان",
    resident: "دستیاران", psychiatrist: "روان‌پزشکان",
})) draft.elements.audiences.add(new Option(label, id));

async function request(path, method = "GET", data) {
    const headers = { "Content-Type": "application/json" };
    if (authorization) headers.Authorization = "Bearer " + authorization;
    const response = await fetch("/api/v1/" + path, {
        method, headers, body: data === undefined ? undefined : JSON.stringify(data), cache: "no-store",
    });
    if (!response.ok) throw new Error(response.status === 401 ? "نشست معتبر نیست." : "درخواست انجام نشد.");
    return response.status === 204 ? undefined : response.json();
}

function actionFor(state) {
    if (state === "draft" && ["admin", "editor"].includes(role)) return ["submit", "ارسال برای بازبینی"];
    if (state === "submitted" && role === "reviewer") return ["approve", "تأیید پزشکی"];
    if (state === "approved" && role === "admin") return ["publish", "انتشار"];
    return undefined;
}

function report(error) { status.textContent = error.message; }

async function list() {
    const entries = await request("editorial");
    revisions.replaceChildren();
    for (const entry of entries) {
        const card = document.createElement("article");
        const title = document.createElement("h3");
        title.textContent = entry.title;
        const version = document.createElement("p");
        version.textContent = [entry.id, entry.version, entry.state, entry.correct_option === null ? "" : `✓ ${entry.correct_option + 1}`].join(" · ");
        const body = document.createElement("p");
        body.textContent = entry.body;
        card.append(title, version, body);
        if (entry.body_en) {
            const translation = document.createElement("p");
            translation.dir = "ltr";
            translation.textContent = entry.body_en;
            card.append(translation);
        }
        const action = actionFor(entry.state);
        if (action) {
            const button = document.createElement("button");
            button.textContent = action[1];
            button.onclick = async () => {
                button.disabled = true;
                try {
                    await request(`editorial/${encodeURIComponent(entry.id)}/${entry.version}/${action[0]}`, "POST");
                    status.textContent = "وضعیت نسخه تغییر کرد.";
                    await list();
                } catch (error) { report(error); }
                finally { button.disabled = false; }
            };
            card.append(button);
        }
        revisions.append(card);
    }
}

login.addEventListener("submit", async event => {
    event.preventDefault();
    try {
        const tokens = await request("auth/login", "POST", Object.fromEntries(new FormData(login)));
        authorization = tokens.access_token;
        role = (await request("account")).role;
        await list();
        status.textContent = "";
        login.hidden = true;
        workspace.hidden = false;
        draft.hidden = !["editor", "admin"].includes(role);
    } catch (error) { authorization = undefined; report(error); }
    finally { login.reset(); }
});

draft.addEventListener("submit", async event => {
    event.preventDefault();
    const form = new FormData(draft);
    const data = Object.fromEntries(form);
    data.audiences = form.getAll("audiences");
    data.parent_id ||= null;
    data.correct_option = data.correct_option ? Number(data.correct_option) - 1 : null;
    try {
        await request("editorial", "POST", data);
        draft.reset();
        status.textContent = "پیش‌نویس ذخیره شد.";
        await list();
    } catch (error) { report(error); }
});

document.querySelector("#logout").onclick = async () => {
    try { await request("auth/logout", "POST"); }
    catch (error) { report(error); }
    finally {
        authorization = undefined;
        role = undefined;
        workspace.hidden = true;
        login.hidden = false;
        revisions.replaceChildren();
    }
};
