// Small enhancements; every page also works without JavaScript.
document.addEventListener("DOMContentLoaded", () => {
    // Ask before destructive admin actions (forms with data-confirm="...").
    document.querySelectorAll("form[data-confirm]").forEach(form => {
        form.addEventListener("submit", event => {
            if (!window.confirm(form.dataset.confirm)) {
                event.preventDefault();
            }
        });
    });

    // Live search: filter the list as you type, ignoring case and accents.
    const search = document.getElementById("search");
    // If the server already filtered (?q=...), keep normal form submission so new searches see everyone.
    if (!search || search.value) {
        return;
    }
    const normalize = s => s.normalize("NFD").replace(/\p{M}+/gu, "").toLowerCase().replace(/\s+/g, " ").trim();
    const rows = [...document.querySelectorAll(".people li")].map(li => {
        const full = normalize(li.dataset.name);
        const [first, ...rest] = full.split(" ");
        return { li, keys: [full, rest.join(" ") + " " + first] };
    });
    const groups = [...document.querySelectorAll(".letter-group")];
    const countNumber = document.getElementById("count-number");
    const noResults = document.getElementById("no-results");

    const apply = () => {
        const needle = normalize(search.value);
        let shown = 0;
        rows.forEach(({ li, keys }) => {
            const match = !needle || keys.some(k => k.includes(needle));
            li.hidden = !match;
            if (match) shown++;
        });
        groups.forEach(g => { g.hidden = !g.querySelector("li:not([hidden])"); });
        countNumber.textContent = shown;
        noResults.classList.toggle("hidden", shown > 0);
    };
    search.addEventListener("input", apply);
    search.form.addEventListener("submit", e => { e.preventDefault(); search.blur(); });
});
