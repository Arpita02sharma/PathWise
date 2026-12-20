// ======================================================
// PATHWISE - MAIN JAVASCRIPT
// ======================================================

const API = ["localhost", "127.0.0.1"].includes(window.location.hostname)
    ? "http://localhost:8080"
    : "https://pathwise-backend-uvjc.onrender.com";
    
// ======================================================
// COMMON HELPERS
// ======================================================

function getStoredUser() {
    try {
        return JSON.parse(localStorage.getItem("pathwiseUser"));
    } catch {
        return null;
    }
}
function saveUser(user) {
    localStorage.setItem("pathwiseUser", JSON.stringify(user));
}

function getUserId(user) {
    return user?.userId ?? user?.id ?? null;
}

// Used for the page timeout only. The server verifies every protected request.
function sessionRemaining(user) {
    if (!getUserId(user) || !user.token) return 0;
    try {
        const parts = user.token.split(".");
        if (parts.length !== 3) return 0;
        const payload = parts[1].replace(/-/g, "+").replace(/_/g, "/");
        const { exp } = JSON.parse(atob(payload));
        return Number.isFinite(exp) ? Math.max(0, exp * 1000 - Date.now()) : 0;
    } catch {
        return 0;
    }
}

async function apiRequest(endpoint, options = {}) {
    const user = getStoredUser();
    const token = user?.token;

    const isPublic =
        endpoint === "/api/users/login" ||
        (endpoint === "/api/users" && options.method === "POST") ||
        (endpoint === "/api/careers" && (!options.method || options.method === "GET"));

    if (!isPublic && !sessionRemaining(user)) {
        logout();
        throw new Error("Session expired. Please log in again.");
    }

    const response = await fetch(`${API}${endpoint}`, {
        ...options,
        headers: {
            "Content-Type": "application/json",
            ...(options.headers || {}),
            ...(!isPublic && token
                ? { Authorization: `Bearer ${token}` }
                : {})
        }
    });

    if (response.status === 401 && !isPublic) {
        if (token === getStoredUser()?.token) logout();
        throw new Error("Session expired. Please log in again.");
    }

    const text = await response.text();
    let data = null;

    if (text) {
        try {
            data = JSON.parse(text);
        } catch {
            data = text;
        }
    }

    if (!response.ok) {
        const message = response.status < 500 ? data?.message : null;
        throw new Error(message || `Request failed (${response.status})`);
    }

    return data;
}

function logout() {
    localStorage.removeItem("pathwiseUser");
    window.location.replace("login.html");
}

document.querySelectorAll(".dashboard-logout, #logoutButton, .logout-btn")
    .forEach(button => {
        button.addEventListener("click", event => {
            event.preventDefault();
            logout();
        });
    });


// ======================================================
// REGISTRATION
// ======================================================

const registerForm = document.getElementById("registerForm");

async function loadRegistrationCareers(select) {
    try {
        const careers = await apiRequest("/api/careers");
        if (!Array.isArray(careers) || !careers.length) throw new Error();
        select.replaceChildren(new Option("Choose your career", ""));
        for (const career of careers) {
            select.add(new Option(career.careerName, career.careerId));
        }
    } catch {
        select.replaceChildren(new Option("Could not load careers. Refresh to retry.", ""));
    }
}

if (registerForm) {
    const careerElement = document.getElementById("careerId") ||
        document.getElementById("careerSelect");
    loadRegistrationCareers(careerElement);

    registerForm.addEventListener("submit", async event => {
        event.preventDefault();

        const name =
            document.getElementById("name")?.value.trim();

        const email =
            document.getElementById("email")?.value.trim();

        const password =
            document.getElementById("password")?.value;

        const careerId = careerElement?.value;

        if (!name || !email || !password?.trim() || !careerId) {
            alert("Please fill in all required fields.");
            return;
        }

        if (password.length < 8 || new TextEncoder().encode(password).length > 72) {
            alert("Use at least 8 characters and no more than 72 bytes for your password.");
            return;
        }

        const payload = {
            name,
            email,
            password,
            careerId: Number(careerId)
        };

        const education =
            document.getElementById("education")?.value;

        const semester =
            document.getElementById("semester")?.value;

        const learningHours =
            document.getElementById("learningHours")?.value;

        if (education) payload.education = education;

        if (semester) {
            payload.semester = Number(semester);
        }

        if (learningHours) {
            payload.learningHours = Number(learningHours);
        }

        try {
            await apiRequest("/api/users", {
                method: "POST",
                body: JSON.stringify(payload)
            });

            alert("Registration successful! Please log in.");
            window.location.href = "login.html";

        } catch (error) {
            alert(error.message || "Registration failed.");
        }
    });
}


// ======================================================
// LOGIN
// ======================================================

const loginForm = document.getElementById("loginForm");

if (loginForm) {
    loginForm.addEventListener("submit", async event => {
        event.preventDefault();

        const email =
            document.getElementById("loginEmail")?.value.trim() ||
            document.getElementById("email")?.value.trim();

        const password =
            document.getElementById("loginPassword")?.value ||
            document.getElementById("password")?.value;

        if (!email || !password?.trim()) {
            alert("Enter your email and password.");
            return;
        }

        try {
            const user = await apiRequest("/api/users/login", {
                method: "POST",
                body: JSON.stringify({ email, password })
            });

            if (!sessionRemaining(user)) {
                alert("Invalid login response.");
                return;
            }

            saveUser(user);
            window.location.href = "dashboard.html";

        } catch (error) {
            alert(error.message || "Could not connect to the server.");
        }
    });
}

 
function formatAttemptDate(value) {
    if (!value) return "Date unavailable";
    const date = new Date(value);
    if (Number.isNaN(date.getTime())) return "Date unavailable";
    return date.toLocaleString(undefined, { dateStyle: "medium", timeStyle: "medium" });
}

function groupAttempts(assessments, userId) {
    const groups = new Map();
    // The API orders by UTC time, then result ID, with undated attempts first.
    // Read backwards to retain the server's full timestamp precision.
    for (let i = assessments.length - 1; i >= 0; i--) {
        const attempt = assessments[i];
        const owner = attempt.user?.userId ?? attempt.userId ?? attempt.user?.id;
        const skillId = Number(attempt.skill?.skillId ?? attempt.skillId);
        if (Number(owner) !== Number(userId) || !Number.isInteger(skillId) || skillId <= 0) continue;

        if (!groups.has(skillId)) groups.set(skillId, []);
        groups.get(skillId).push(attempt);
    }
    return groups;
}

function renderAssessmentHistory(groups, emptyMessage = "Your first assessment will appear here.") {
    const list = document.getElementById("historyList");
    const template = document.getElementById("skillHistory");
    const toggle = document.getElementById("historyToggle");
    if (!list || !template || !toggle) return;

    list.replaceChildren();
    if (!groups.size) list.textContent = emptyMessage;

    for (const attempts of groups.values()) {
        const [latest, previous] = attempts;
        const section = template.content.firstElementChild.cloneNode(true);
        section.querySelector(".history-name strong").textContent = latest.skill?.skillName ?? "Unknown skill";
        section.querySelector(".history-name small").textContent =
            `${attempts.length} ${attempts.length === 1 ? "attempt" : "attempts"}`;
        section.querySelector(".latest-score").textContent = `${latest.skillLevel}%`;
        section.querySelector(".previous-score").textContent = previous ? `${previous.skillLevel}%` : "N/A";

        const points = section.querySelector(".point-change");
        const relative = section.querySelector(".relative-change");
        const reason = section.querySelector(".history-reason");
        points.textContent = "N/A";
        relative.textContent = "N/A";
        if (previous) {
            const change = latest.skillLevel - previous.skillLevel;
            const sign = change > 0 ? "+" : "";
            points.textContent = sign + change;
            if (previous.skillLevel > 0) {
                const percent = (change / previous.skillLevel) * 100;
                relative.textContent = `${sign}${Number(percent.toFixed(1))}%`;
            }
        }
        if (!previous || previous.skillLevel === 0) {
            reason.hidden = false;
            reason.textContent = previous
                ? "Relative change is undefined from a previous score of 0%."
                : "Take another assessment in this skill to compare scores.";
        }

        const rows = section.querySelector(".history-attempts");
        attempts.forEach((attempt, index) => {
            const row = document.createElement("li");
            const label = document.createElement("span");
            const date = document.createElement("span");
            const score = document.createElement("strong");
            label.textContent = `Attempt ${attempts.length - index}`;
            date.textContent = formatAttemptDate(attempt.attemptedAt);
            score.textContent = `${attempt.skillLevel}%`;
            row.append(label, date, score);
            rows.appendChild(row);
        });
        list.appendChild(section);
    }

    // groupAttempts already orders distinct skills by their most recent attempt.
    const olderSkills = Array.from(list.children).slice(3);
    function setExpanded(expanded) {
        for (const section of olderSkills) {
            section.hidden = !expanded;
            if (!expanded) section.open = false;
        }
        toggle.setAttribute("aria-expanded", String(expanded));
        toggle.textContent = expanded ? "Show less" : "View full assessment history";
    }

    toggle.hidden = olderSkills.length === 0;
    setExpanded(false);
    toggle.onclick = () => setExpanded(toggle.getAttribute("aria-expanded") !== "true");
}

// Skill IDs differ between catalogs. Share one reviewed reading list per skill name.
const learningResources = new Map([
    ["java", {
        practice: "Print the numbers from 1 to 10, then change the loop to print only even numbers.",
        readings: [
            { title: "Dev.java · First program", url: "https://dev.java/learn/first-steps/first-java-code/getting-started/" },
            { title: "Dev.java · Loops and conditions", url: "https://dev.java/learn/language/constructs/basics/controlling-flow/" }
        ]
    }],
    ["spring boot", {
        practice: "Build a greeting page that accepts a name and uses a default when the name is missing.",
        readings: [
            { title: "Spring · First Boot application", url: "https://spring.io/guides/gs/spring-boot/" },
            { title: "Spring · MVC greeting page", url: "https://spring.io/guides/gs/serving-web-content/" }
        ]
    }],
    ["sql", {
        practice: "Join students to their courses and filter the results to one course.",
        readings: [
            { title: "MySQL · Filter rows", url: "https://dev.mysql.com/doc/refman/8.4/en/selecting-rows.html" },
            { title: "SQLBolt · Practice joins", url: "https://sqlbolt.com/lesson/select_queries_with_joins" }
        ]
    }],
    ["mysql", {
        practice: "Create a practice table for books, insert two rows and check the stored values.",
        readings: [
            { title: "MySQL · Create a table", url: "https://dev.mysql.com/doc/refman/8.4/en/creating-tables.html" },
            { title: "MySQL · Load data", url: "https://dev.mysql.com/doc/refman/8.4/en/loading-tables.html" }
        ]
    }],
    ["html", {
        practice: "Build a contact form with a label for each field and a submit button.",
        readings: [
            { title: "MDN · Structure a page", url: "https://developer.mozilla.org/en-US/docs/Learn_web_development/Getting_started/Your_first_website/Creating_the_content" },
            { title: "MDN · Build a form", url: "https://developer.mozilla.org/en-US/docs/Learn_web_development/Extensions/Forms/Your_first_form" }
        ]
    }],
    ["css", {
        practice: "Style a set of cards and use flexbox to wrap them on narrow screens.",
        readings: [
            { title: "MDN · Style a page", url: "https://developer.mozilla.org/en-US/docs/Learn_web_development/Getting_started/Your_first_website/Styling_the_content" },
            { title: "MDN · Flexbox", url: "https://developer.mozilla.org/en-US/docs/Learn_web_development/Core/CSS_layout/Flexbox" }
        ]
    }],
    ["javascript", {
        practice: "Build a number guessing game and use a click handler to display a hint.",
        readings: [
            { title: "MDN · First JavaScript game", url: "https://developer.mozilla.org/en-US/docs/Learn_web_development/Core/Scripting/A_first_splash" },
            { title: "MDN · Handle events", url: "https://developer.mozilla.org/en-US/docs/Learn_web_development/Core/Scripting/Events" }
        ]
    }],
    ["react", {
        practice: "Build a board from reusable square components and track moves in state.",
        readings: [
            { title: "React · Components and state", url: "https://react.dev/learn" },
            { title: "React · Tic-tac-toe tutorial", url: "https://react.dev/learn/tutorial-tic-tac-toe" }
        ]
    }],
    ["python", {
        practice: "Write a function that loops through a list of scores and counts passing grades.",
        readings: [
            { title: "Python · Numbers, text and lists", url: "https://docs.python.org/3/tutorial/introduction.html" },
            { title: "Python · Loops and functions", url: "https://docs.python.org/3/tutorial/controlflow.html" }
        ]
    }],
    ["data structures", {
        practice: "Insert and find items in an ArrayList and a LinkedList. Compare the work each operation takes.",
        readings: [
            { title: "Dev.java · The List interface", url: "https://dev.java/learn/api/collections-and-streams/collections-framework/lists/" },
            { title: "GeeksforGeeks · ArrayList vs LinkedList", url: "https://www.geeksforgeeks.org/java/arraylist-vs-linkedlist-java/" }
        ]
    }],
    ["algorithms", {
        practice: "Sort a short list by hand, then trace a binary search for a missing value.",
        readings: [
            { title: "GeeksforGeeks · Insertion sort", url: "https://www.geeksforgeeks.org/dsa/insertion-sort-algorithm/" },
            { title: "GeeksforGeeks · Binary search", url: "https://www.geeksforgeeks.org/dsa/binary-search/" }
        ]
    }],
    ["git", {
        practice: "In a practice repository, review a small change, commit it on a branch and merge it.",
        readings: [
            { title: "Pro Git · Record changes", url: "https://git-scm.com/book/en/v2/Git-Basics-Recording-Changes-to-the-Repository" },
            { title: "Pro Git · Branch and merge", url: "https://git-scm.com/book/en/v2/Git-Branching-Basic-Branching-and-Merging" }
        ]
    }],
    ["rest api", {
        practice: "Design a GET endpoint for a greeting and inspect its JSON response.",
        readings: [
            { title: "IBM · REST fundamentals", url: "https://www.ibm.com/think/topics/rest-apis" },
            { title: "Spring · Build a REST service", url: "https://spring.io/guides/gs/rest-service/" }
        ]
    }],
    ["oop", {
        practice: "Create a Vehicle class and a Bicycle subclass. Override a method and call it on both objects.",
        readings: [
            { title: "Dev.java · Create objects", url: "https://dev.java/learn/language/oop/classes-objects/creating-objects/" },
            { title: "Dev.java · Inheritance", url: "https://dev.java/learn/language/oop/inheritance/what-is-inheritance/" }
        ]
    }],
    ["data analysis", {
        practice: "Read a CSV file and compare the mean and median of a numeric column across groups.",
        readings: [
            { title: "pandas · Read a CSV", url: "https://pandas.pydata.org/docs/getting_started/intro_tutorials/02_read_write.html" },
            { title: "pandas · Summary statistics", url: "https://pandas.pydata.org/docs/getting_started/intro_tutorials/06_calculate_statistics.html" }
        ]
    }]
]);

function addLearningResource(container, skillName, showPractice = false) {
    const resource = learningResources.get(skillName?.trim().toLowerCase());
    if (!resource) return;

    if (showPractice) {
        const practice = document.createElement("p");
        practice.textContent = resource.practice;
        container.appendChild(practice);
    }

    const links = document.createElement("div");
    links.className = "resource-links";
    links.setAttribute("role", "group");
    links.setAttribute("aria-label", `Free reading for ${skillName}`);
    for (const reading of resource.readings) {
        const link = document.createElement("a");
        link.className = "resource-link";
        link.href = reading.url;
        link.target = "_blank";
        link.rel = "noopener noreferrer";
        link.textContent = `${reading.title} ↗`;
        link.setAttribute("aria-label", `${reading.title} (opens in a new tab)`);
        links.appendChild(link);
    }
    container.appendChild(links);
}

const assessmentPrompt = "“Even Spider-Man had to take his first swing.” Complete an assessment to see your skill gaps and learning resources.";

function summarizeSkillGaps(skills) {
    // Both endpoints return the user's latest score. A recorded zero is still assessed.
    const assessed = skills
        .filter(skill => skill.assessed === true)
        .map(skill => ({
            ...skill,
            gap: skill.gap == null ? null : Math.max(0, Number(skill.gap))
        }))
        .sort((a, b) => (b.gap ?? -1) - (a.gap ?? -1));

    return { assessed, gaps: assessed.filter(skill => skill.gap > 0) };
}

function renderReadiness(data, message) {
    const ring = document.getElementById("readinessRing");
    const summary = document.getElementById("readinessSummary");
    const counts = document.getElementById("readinessCounts");
    const note = document.getElementById("priorityNote");
    const list = document.getElementById("skillGapList");
    const template = document.getElementById("learningItem");
    const percentage = data?.readinessPercentage;
    const { assessed, gaps } = summarizeSkillGaps(data?.skills ?? []);

    document.getElementById("careerReadiness").textContent =
        Number.isFinite(percentage) ? `${percentage}%` : "—";
    ring.style.setProperty("--readiness", `${percentage ?? 0}%`);
    document.getElementById("skillGaps").textContent = data ? gaps.length : "—";
    counts.textContent = "";
    list.replaceChildren();
    if (!data) {
        summary.textContent = message;
        note.textContent = "Learning priorities are unavailable.";
        return;
    }

    summary.textContent = data.requiredPoints > 0
        ? `${data.earnedPoints} of ${data.requiredPoints} target points earned`
        : "No positive skill targets are set for this career.";
    counts.textContent = `Required skills · ${data.assessedCount} assessed · ${data.unassessedCount} unassessed`;
    if (!assessed.length) {
        note.textContent = assessmentPrompt;
        return;
    }
    if (!gaps.length) {
        note.textContent = "Great work! You've met the target for every career skill you've assessed.";
        return;
    }

    note.textContent = "Start with the largest gap. Gaps are measured in percentage points (pp).";
    for (const skill of gaps.slice(0, 2)) {
        const row = template.content.firstElementChild.cloneNode(true);
        row.querySelector("strong").textContent = skill.skillName;
        row.querySelector(".gap-badge").textContent = `${skill.gap} pp gap`;
        row.querySelector(".learning-status").textContent =
            `Assessed · Current ${skill.currentLevel}% · Target ${skill.requiredLevel}%`;
        addLearningResource(row, skill.skillName, true);
        list.appendChild(row);
    }
}

async function loadDashboardData() {
    const user = getStoredUser();
    const userId = getUserId(user);

    if (!userId) {
        window.location.href = "login.html";
        return;
    }
    const userNameElement = document.getElementById("userName");

if (userNameElement) {
    userNameElement.textContent = user?.name || "Student";
}

    try {
        // LOAD USER PROFILE
        const userData = await apiRequest(`/api/users/${userId}`);

       


        // LOAD SAVED CAREER
        const careerNameElement = document.getElementById("careerGoal");

        let careerId =
            userData.career?.careerId ??
            userData.selectedCareer?.careerId ??
            userData.careerId ??
            user?.career?.careerId ??
            user?.careerId ??
            user?.selectedCareerId ??
            null;

        let careerName =
            userData.career?.careerName ??
            userData.career?.name ??
            userData.selectedCareer?.careerName ??
            userData.careerName ??
            user?.career?.careerName ??
            user?.career?.name ??
            user?.careerName ??
            "";

        // Resolve the career name from the careers API if needed.
        if (careerId && !careerName) {
            try {
                const careers = await apiRequest("/api/careers");

                if (Array.isArray(careers)) {
                    const matchedCareer = careers.find(item =>
                        Number(item.careerId ?? item.id) === Number(careerId)
                    );

                    careerName =
                        matchedCareer?.careerName ??
                        matchedCareer?.name ??
                        "";
                }
            } catch (error) {
                console.warn("Could not load career details.");
            }
        }

        if (careerNameElement) {
            careerNameElement.textContent =
                careerName || "Choose your career";
        }

        // LOAD ASSESSMENTS
        let attemptsBySkill = new Map();
        let historyLoadFailed = false;

        try {
            const result = await apiRequest("/api/assessments");
            if (!Array.isArray(result)) throw new Error("Unexpected assessment history.");
            attemptsBySkill = groupAttempts(result, userId);
            renderAssessmentHistory(attemptsBySkill);
        } catch (error) {
            historyLoadFailed = true;
            renderAssessmentHistory(new Map(), "Could not load assessment history. Refresh to try again.");
        }

        const skillsAssessedElement =
            document.getElementById("skillsAssessed");

        if (skillsAssessedElement) {
            skillsAssessedElement.textContent = historyLoadFailed ? "—" : attemptsBySkill.size;
        }

        // Readiness includes all required skills. Roadmap completion is fetched separately.
        if (careerId) {
            try {
                const readiness = await apiRequest(
                    `/api/skill-gaps/readiness?userId=${userId}&careerId=${careerId}`
                );
                if (!Array.isArray(readiness?.skills)) throw new Error("Invalid readiness response.");
                renderReadiness(readiness);
            } catch (error) {
                renderReadiness(null, "Could not load career readiness. Refresh to try again.");
            }
        } else {
            renderReadiness(null, "Choose a career to see your readiness.");
        }

// DISPLAY ACTUAL USER SKILLS

const userSkillsList =
    document.getElementById("userSkillsList");

if (userSkillsList) {

    userSkillsList.innerHTML = "";

    const latestAssessments = Array.from(attemptsBySkill.values(), attempts => attempts[0]);

    if (historyLoadFailed) {
        userSkillsList.textContent = "Could not load assessed skills.";
    } else if (latestAssessments.length === 0) {

        userSkillsList.textContent =
            "No skills assessed yet. Take your first assessment.";

    } else {

        const colors = [
            "purple-fill",
            "pink-fill",
            "yellow-fill",
            "blue-fill"
        ];

        latestAssessments.forEach((assessment, index) => {

                const skillName =
                    assessment.skill?.skillName ?? "Unknown Skill";

                const score = Number(
                    assessment.skillLevel ?? 0
                );

                const percentage = Number.isFinite(score)
                    ? Math.max(0, Math.min(100, score))
                    : 0;

                const color = colors[index % colors.length];

                const item = document.createElement("div");

                item.className = "skill-item";

                item.innerHTML = `
                    <div class="skill-info">
                        <span class="skill-name"></span>

                        <strong class="skill-percentage">
                            ${percentage}%
                        </strong>
                    </div>

                    <div class="progress-bar">
                        <div
                            class="progress-fill ${color}"
                            style="width: ${percentage}%;">
                        </div>
                    </div>
                `;

                item.querySelector(".skill-name").textContent =
                    skillName;

                userSkillsList.appendChild(item);
            });
    }
}

// LOAD CAREER-SPECIFIC ROADMAP ITEMS

let userRoadmaps = [];
let roadmapLoadFailed = false;

if (careerId) {
    try {
        const result = await apiRequest(
            `/api/roadmaps?userId=${userId}&careerId=${careerId}`
        );

        if (!Array.isArray(result)) {
            throw new Error("Unexpected roadmap response.");
        }

        userRoadmaps = result;

    } catch (error) {
        roadmapLoadFailed = true;
        console.warn("Roadmaps could not be loaded.");
    }
}

// UPDATE ROADMAP COUNT

const roadmapCountElement =
    document.getElementById("roadmapItems");

if (roadmapCountElement) {
    roadmapCountElement.textContent =
        roadmapLoadFailed ? "—" : userRoadmaps.length;
}

// RENDER DASHBOARD ROADMAP PREVIEW

const dashboardRoadmapList =
    document.getElementById("roadmapList");

if (dashboardRoadmapList) {

    dashboardRoadmapList.innerHTML = "";

    if (roadmapLoadFailed) {

        dashboardRoadmapList.textContent =
            "Could not load your roadmap.";

    } else if (!careerId) {

        dashboardRoadmapList.textContent =
            "Choose your career to see your roadmap.";

    } else if (userRoadmaps.length === 0) {

        dashboardRoadmapList.textContent =
            "No roadmap available yet. Complete a skill assessment.";

    } else {

        userRoadmaps.slice(0, 3).forEach((item, index) => {

            const row = document.createElement("div");
            row.className = "roadmap-item";

            const number = document.createElement("div");
            number.className = "roadmap-number";
            number.textContent =
                String(index + 1).padStart(2, "0");

            const content = document.createElement("div");
            content.className = "roadmap-content";

            const title = document.createElement("h3");
            title.textContent =
                item.skill?.skillName ?? "Learning Step";

            const description = document.createElement("p");
            description.textContent =
                item.learningResource ??
                "Work on this skill to improve your knowledge.";

            content.append(title, description);

            const status = document.createElement("span");

            const currentStatus =
                String(item.status ?? "NOT_STARTED")
                    .toUpperCase();

            status.className = "roadmap-status";

            switch (currentStatus) {

                case "COMPLETED":
                    status.classList.add("completed");
                    status.textContent = "Completed";
                    break;

                case "IN_PROGRESS":
                    status.classList.add("in-progress");
                    status.textContent = "In progress";
                    break;

                default:
                    status.classList.add("not-started");
                    status.textContent = "Not started";
            }

            row.append(number, content, status);

            dashboardRoadmapList.appendChild(row);
        });
    }
}

// LOAD CAREER-SPECIFIC ROADMAP PROGRESS

const progressElement =
    document.getElementById("progress");

if (progressElement) {

    progressElement.textContent = "0%";

    if (careerId) {
        try {

            const progress = await apiRequest(
                `/api/roadmaps/progress?userId=${userId}&careerId=${careerId}`
            );

            const progressValue = Number(progress);

            if (!Number.isFinite(progressValue)) {
                throw new Error("Invalid progress response.");
            }

            progressElement.textContent =
                `${Math.round(progressValue)}%`;

        } catch (error) {

            console.warn("Roadmap progress unavailable.");

            progressElement.textContent = "—";
        }
    }
}



        if (window.location.hash === "#assessmentHistory") {
            document.getElementById("assessmentHistory")?.scrollIntoView();
        }
    } catch (error) {
        renderReadiness(null, "Could not load career readiness. Refresh to try again.");
        const history = document.getElementById("historyList");
        if (history && !history.childElementCount) {
            history.textContent = "Could not load assessment history. Refresh to try again.";
        }
        console.error("Could not load dashboard.");
    }
}

// ======================================================
// CAREER AND SKILL ASSESSMENT
// ======================================================

const skillSelect = document.getElementById("skillSelect");

if (skillSelect) {
    let questions = [];
    let currentIndex = 0;
    let selectedAnswer = null;
    let answers = [];
    let selectedSkillId = null;
    let selectedCareerId = null;
    let submitting = false;
    let assessmentSaved = false;
    let questionRequest = 0;

    const questionText =
        document.getElementById("questionText");

    const optionButtons =
        document.querySelectorAll(".option");

    const nextButton =
        document.getElementById("nextButton");

    const skillTitle =
        document.getElementById("skillTitle");

    const currentQuestion =
        document.getElementById("currentQuestion");

    const questionNumber =
        document.getElementById("questionNumber");

    const totalQuestions =
        document.getElementById("totalQuestions");

    const assessmentProgress =
        document.getElementById("assessmentProgress");


    // ------------------------------------------
    // LOAD CAREERS
    // ------------------------------------------

async function loadSavedCareer() {
    const user = getStoredUser();
    const userId = getUserId(user);

    if (!userId) {
        window.location.href = "login.html";
        return;
    }

    skillSelect.disabled = true;

    try {
        const profile = await apiRequest(
            `/api/users/${userId}`
        );

        selectedCareerId = Number(
            profile.careerId ??
            profile.career?.careerId ??
            0
        );

        if (!selectedCareerId) {
            skillSelect.innerHTML =
                '<option value="">No career assigned</option>';
            return;
        }

        await loadSkillsForCareer(selectedCareerId);

    } catch (error) {
        console.error("Could not load career.");

        skillSelect.innerHTML =
            '<option value="">Could not load your career</option>';
    }
}

    // ------------------------------------------
    // LOAD SKILLS FOR SELECTED CAREER
    // ------------------------------------------

    async function loadSkillsForCareer(careerId) {
        skillSelect.innerHTML =
            '<option value="">Loading skills...</option>';

        skillSelect.disabled = true;

        resetAssessment();

        if (!careerId) {
            skillSelect.innerHTML =
                '<option value="">Choose a career first</option>';

            return;
        }

        try {
            const [roleSkills, skills] = await Promise.all([
                apiRequest("/api/role-skills"),
                apiRequest("/api/skills")
            ]);

            if (!Array.isArray(roleSkills) ||
                !Array.isArray(skills)) {
                throw new Error("Unexpected skills response.");
            }

            const matchingRoleSkills = roleSkills.filter(item => {
                const roleId =
                    item.career?.careerId ??
                    item.careerId ??
                    item.role?.careerId ??
                    item.role?.roleId ??
                    item.roleId;

                return Number(roleId) === Number(careerId);
            });

            const availableSkillIds = new Set(
                matchingRoleSkills
                    .map(item =>
                        item.skill?.skillId ??
                        item.skillId
                    )
                    .filter(id => id != null)
                    .map(Number)
            );

            const matchingSkills = skills.filter(skill =>
                availableSkillIds.has(
                    Number(skill.skillId ?? skill.id)
                )
            );

            skillSelect.innerHTML =
                '<option value="">Choose a skill</option>';

            matchingSkills.forEach(skill => {
                const id = skill.skillId ?? skill.id;

                const name =
                    skill.skillName ??
                    skill.name ??
                    "Unnamed skill";

                const option = document.createElement("option");
                option.value = id;
                option.textContent = name;

                skillSelect.appendChild(option);
            });

            if (matchingSkills.length === 0) {
                skillSelect.innerHTML =
                    '<option value="">No skills found for this career</option>';
                return;
            }

            skillSelect.disabled = false;

        } catch (error) {
            console.error("Could not load skills.");

            skillSelect.innerHTML =
                '<option value="">Could not load skills</option>';
        }
    }


    // ------------------------------------------
    // RESET ASSESSMENT
    // ------------------------------------------

    function resetAssessment() {
        questions = [];
        currentIndex = 0;
        selectedAnswer = null;
        answers = [];
        selectedSkillId = null;
        submitting = false;
        assessmentSaved = false;

        optionButtons.forEach(button => {
            button.classList.remove("selected");
            button.disabled = true;
            button.style.display = "";
            const key = button.dataset.answer;
            document.getElementById("option" + key).textContent = "Option " + key;
        });

        if (skillTitle) {
            skillTitle.textContent = "Choose a skill";
        }

        if (questionText) {
            questionText.textContent =
                "Select a skill to begin your assessment.";
        }

        if (currentQuestion) {
            currentQuestion.textContent = "0";
        }

        if (questionNumber) {
            questionNumber.textContent = "0";
        }

        if (totalQuestions) {
            totalQuestions.textContent = "0";
        }

        if (assessmentProgress) {
            assessmentProgress.style.width = "0%";
        }

        if (nextButton) {
            nextButton.textContent = "Next Question";
            nextButton.disabled = true;
        }
    }


    // ------------------------------------------
    // LOAD QUESTIONS FOR A SKILL
    // ------------------------------------------

    async function loadQuestions(skillId) {
        const request = ++questionRequest;
        resetAssessment();

        if (!skillId) return;

        selectedSkillId = Number(skillId);

        const selectedOption =
            skillSelect.options[skillSelect.selectedIndex];

        if (skillTitle && selectedOption) {
            skillTitle.textContent = selectedOption.textContent;
        }

        if (questionText) {
            questionText.textContent = "Loading questions...";
        }

        try {
            const allQuestions =
                await apiRequest("/api/questions");
            if (request !== questionRequest) return;

            if (!Array.isArray(allQuestions)) {
                throw new Error("Unexpected questions response.");
            }

            questions = allQuestions
                .filter(question => {
                    const id =
                        question.skill?.skillId ??
                        question.skillId;

                    return Number(id) === Number(skillId);
                })
                .slice(0, 10);

            if (questions.length === 0) {
                if (questionText) {
                    questionText.textContent =
                        "No questions are available for this skill yet.";
                }

                return;
            }

            if (totalQuestions) {
                totalQuestions.textContent = questions.length;
            }

            if (nextButton) {
                nextButton.disabled = false;
            }

            showQuestion();

        } catch (error) {
            if (request !== questionRequest) return;

            if (questionText) {
                questionText.textContent =
                    "Could not load questions. Check your server.";
            }
        }
    }


    // ------------------------------------------
    // DISPLAY CURRENT QUESTION
    // ------------------------------------------

    function showQuestion() {
        if (!questions.length ||
            currentIndex >= questions.length) {
            return;
        }

        selectedAnswer = null;

        const question = questions[currentIndex];

        if (questionText) {
            questionText.textContent =
                question.questionText ??
                question.question ??
                "Question text unavailable.";
        }

        if (currentQuestion) {
            currentQuestion.textContent = currentIndex + 1;
        }

        if (questionNumber) {
            questionNumber.textContent = currentIndex + 1;
        }

        if (totalQuestions) {
            totalQuestions.textContent = questions.length;
        }

        if (assessmentProgress) {
            assessmentProgress.style.width =
                `${((currentIndex + 1) / questions.length) * 100}%`;
        }

        const optionValues = {
            A: question.optionA ?? question.option1,
            B: question.optionB ?? question.option2,
            C: question.optionC ?? question.option3,
            D: question.optionD ?? question.option4
        };

        optionButtons.forEach(button => {
            const key = button.dataset.answer;

            button.classList.remove("selected");
            button.disabled = optionValues[key] == null;
            button.style.display = button.disabled ? "none" : "";
            if (!button.disabled) {
                document.getElementById("option" + key).textContent = optionValues[key];
            }
        });

        if (nextButton) {
            nextButton.disabled = true;

            nextButton.textContent =
                currentIndex === questions.length - 1
                    ? "Submit Assessment"
                    : "Next Question";
        }
    }


    // ------------------------------------------
    // SELECT AN ANSWER
    // ------------------------------------------

    optionButtons.forEach(button => {
        button.addEventListener("click", () => {
            if (!questions.length || submitting || assessmentSaved) return;

            optionButtons.forEach(item =>
                item.classList.remove("selected")
            );

            button.classList.add("selected");

            selectedAnswer = button.dataset.answer;

            if (nextButton) {
                nextButton.disabled = false;
            }
        });
    });


    // ------------------------------------------
    // REVIEW THE SAVED ATTEMPT
    // ------------------------------------------

    const resultPanel = document.getElementById("assessmentResult");
    const retryRoadmap = document.getElementById("retryRoadmap");

    function showResult(result) {
        document.getElementById("resultTitle").textContent = result.skill.skillName;
        const readings = document.getElementById("resultReadings");
        readings.replaceChildren();
        addLearningResource(readings, result.skill.skillName);
        document.getElementById("resultDate").textContent = formatAttemptDate(result.attemptedAt);
        document.getElementById("resultScore").textContent = `${result.skillLevel}%`;
        document.getElementById("resultCounts").textContent =
            `${result.correctCount} correct · ${result.review.length - result.correctCount} incorrect`;

        const list = document.getElementById("answerReview");
        const template = document.getElementById("reviewItem");
        list.replaceChildren();
        result.review.forEach((item, index) => {
            const question = questions.find(q => q.questionId === item.questionId);
            const answerText = letter => {
                const text = question?.["option" + letter];
                return text ? `${letter}. ${text}` : letter;
            };
            const row = template.content.firstElementChild.cloneNode(true);
            row.className = item.correct ? "correct" : "incorrect";
            row.querySelector(".mini-label").textContent = `QUESTION ${index + 1}`;
            row.querySelector(".review-status").textContent = item.correct ? "Correct" : "Incorrect";
            row.querySelector("h3").textContent = item.question;
            row.querySelector(".selected-answer").textContent = answerText(item.selectedAnswer);
            row.querySelector(".correct-answer").textContent = answerText(item.correctAnswer);
            if (item.explanation?.trim()) {
                const explanation = row.querySelector(".answer-explanation");
                explanation.textContent = item.explanation.trim();
                explanation.hidden = false;
            }
            list.appendChild(row);
        });

        document.querySelector(".assessment-intro").hidden = true;
        document.getElementById("assessmentQuiz").hidden = true;
        resultPanel.hidden = false;
        document.getElementById("resultTitle").focus({ preventScroll: true });
        window.scrollTo({ top: 0, behavior: "instant" });
    }

    async function updateRoadmap(userId) {
        if (!assessmentSaved || getUserId(getStoredUser()) !== userId) return;
        const status = document.getElementById("roadmapUpdate");
        retryRoadmap.hidden = true;
        status.textContent = "Updating your roadmap...";
        try {
            await apiRequest(
                `/api/roadmaps/generate?userId=${userId}&careerId=${selectedCareerId}`,
                { method: "POST" }
            );
            status.textContent = "Roadmap updated.";
        } catch (error) {
            if (!sessionRemaining(getStoredUser())) return;
            status.textContent = "Your score is saved. The roadmap update failed.";
            retryRoadmap.hidden = false;
        }
    }

    // Keep answer details out of the browser's back/forward cache.
    window.addEventListener("pagehide", () => {
        if (assessmentSaved) {
            resultPanel.hidden = true;
            document.getElementById("answerReview").replaceChildren();
        }
    });
    window.addEventListener("pageshow", event => {
        if (event.persisted && assessmentSaved) window.location.reload();
    });

    async function submitAssessment() {
        const user = getStoredUser();
        const userId = getUserId(user);

        if (!userId) {
            alert("Please log in before taking an assessment.");
            window.location.href = "login.html";
            return;
        }

        if (!selectedCareerId || !selectedSkillId) {
            alert("Choose a career and skill first.");
            return;
        }

        if (answers.length !== questions.length) {
            alert("Please answer every question.");
            return;
        }

        submitting = true;
        skillSelect.disabled = true;

        if (nextButton) {
            nextButton.disabled = true;
            nextButton.textContent = "Submitting...";
        }

        let result;
        try {
            result = await apiRequest("/api/assessments", {
                method: "POST",
                body: JSON.stringify({
                    userId: Number(userId),
                    skillId: Number(selectedSkillId),
                    answers
                })
            });
        } catch (error) {
            if (!sessionRemaining(getStoredUser())) return;
            alert("Submission not confirmed. Check the dashboard before retrying. " + error.message);
            submitting = false;
            skillSelect.disabled = false;

            if (nextButton) {
                nextButton.disabled = false;
                nextButton.textContent = "Retry Submission";
            }
            return;
        }

        assessmentSaved = true;
        submitting = false;
        if (getStoredUser()?.token !== user.token) return;
        optionButtons.forEach(button => { button.disabled = true; });
        showResult(result);
        questions = [];
        answers = [];
        selectedAnswer = null;
        retryRoadmap.onclick = () => updateRoadmap(userId);
        await updateRoadmap(userId);
    }


    // ------------------------------------------
    // NEXT QUESTION / FINISH
    // ------------------------------------------

    if (nextButton) {
        nextButton.addEventListener("click", async () => {
            if (submitting || assessmentSaved) return;

            if (!selectedAnswer) {
                alert("Please select an answer first.");
                return;
            }

            answers[currentIndex] = selectedAnswer;

            if (currentIndex < questions.length - 1) {
                currentIndex++;
                showQuestion();
                return;
            }

            await submitAssessment();
        });
    }


    // ------------------------------------------
    // DROPDOWN EVENTS
    // ------------------------------------------// Initial state

    skillSelect.addEventListener("change", async () => {
        await loadQuestions(skillSelect.value);
    });


// Initial state
resetAssessment();
loadSavedCareer();
}
// ===================async function loadCareers()===================================
// SKILL ANALYSIS PAGE
// ======================================================

async function loadSkillAnalysis() {
    const user = getStoredUser();
    const userId = getUserId(user);

    const careerElement =
        document.getElementById("analysisCareer");

    const gapCountElement =
        document.getElementById("analysisGapCount");

    const biggestGapElement =
        document.getElementById("biggestGap");

    const analysisList =
        document.getElementById("analysisList");

    if (!analysisList) return;

    if (!userId) {
        window.location.href = "login.html";
        return;
    }

    analysisList.innerHTML = `
        <div class="analysis-loading">
            <span>✦</span>
            <p>Analyzing your skills...</p>
        </div>
    `;

    try {
        const profile = await apiRequest(
            `/api/users/${userId}`
        );

        // Your user response may not include career information.
        let careerId =
            profile.career?.careerId ??
            profile.careerId ??
            user.career?.careerId ??
            user.careerId;

        let careerName =
    profile.careerName ??
    profile.career?.careerName ??
    profile.career?.name ??
    user.careerName ??
    user.career?.careerName ??
    user.career?.name ??
    "";

        // If the profile does not contain a career, try the careers API.
        if (!careerId) {
            const careers = await apiRequest("/api/careers");

            if (Array.isArray(careers)) {
                const matchingCareer = careers.find(career =>
                    Number(career.careerId ?? career.id) ===
                    Number(user.careerId ?? user.career?.careerId)
                );

                if (matchingCareer) {
                    careerId =
                        matchingCareer.careerId ??
                        matchingCareer.id;

                    careerName =
                        matchingCareer.careerName ??
                        matchingCareer.name;
                }
            }
        }

        if (careerElement) {
    careerElement.textContent =
        profile.careerName || "Career not available";
}

        if (!careerId) {
            if (gapCountElement) {
                gapCountElement.textContent = "0";
            }

            if (biggestGapElement) {
                biggestGapElement.textContent = "—";
            }

            analysisList.innerHTML = `
                <div class="analysis-loading">
                    <p>
                        Your career goal could not be found.
                        Please check your selected career.
                    </p>
                </div>
            `;

            return;
        }

        const skills = await apiRequest(
            `/api/skill-gaps/full?userId=${userId}&careerId=${careerId}`
        );
        if (!Array.isArray(skills)) throw new Error("Unexpected skill analysis response.");
        const { assessed, gaps } = summarizeSkillGaps(skills);

        if (gapCountElement) {
            gapCountElement.textContent = gaps.length;
        }

        if (biggestGapElement) {
            biggestGapElement.textContent =
                `${Math.round(gaps[0]?.gap ?? 0)} pp`;
        }

        analysisList.innerHTML = "";

        if (!assessed.length) {
            analysisList.innerHTML = `
                <div class="analysis-loading">
                    <p>${assessmentPrompt}</p>
                </div>
            `;

            return;
        }

        assessed.forEach(skill => {
            const skillName = skill.skillName ?? "Skill";

            const currentLevel = Math.max(
                0,
                Math.min(
                    100,
                    Number(
                        skill.currentLevel ??
                        skill.currentScore ??
                        skill.userScore ??
                        0
                    )
                )
            );

            const gapValue = skill.gap;

            const card = document.createElement("div");
            card.className = "analysis-skill-item";

            const heading = document.createElement("div");
            heading.className = "analysis-skill-top";

            const name = document.createElement("h3");
            name.textContent = skillName;

            const gapLabel = document.createElement("span");

            gapLabel.textContent =
                gapValue === null
                    ? "N/A"
                    : `${Math.round(gapValue)} pp gap`;

            heading.append(name, gapLabel);

            const description = document.createElement("p");

            if (gapValue === null) {

                description.textContent =
                    "This skill has been assessed but is not required for your selected career.";

            } else if (gapValue > 0) {

                description.textContent =
                    "This skill needs more practice for your career goal.";

            } else {

                description.textContent =
                    "You have reached the required level for this skill.";
            }

            const progressTrack = document.createElement("div");
            progressTrack.className = "analysis-progress-track";

            const progressBar = document.createElement("div");
            progressBar.className = "analysis-progress-bar";
            progressBar.style.width = `${currentLevel}%`;

            progressTrack.appendChild(progressBar);

            const requiredLevel = skill.requiredLevel;

            const levelText = document.createElement("p");

            levelText.style.display = "flex";
            levelText.style.justifyContent = "space-between";
            levelText.style.flexWrap = "wrap";
            levelText.style.gap = "8px";

            const currentLevelText = document.createElement("span");

            currentLevelText.textContent =
                `Current level: ${Math.round(currentLevel)}%`;

            const requiredLevelText = document.createElement("span");

            requiredLevelText.textContent =
                requiredLevel == null
                    ? "Required level: N/A"
                    : `Required level: ${Math.round(requiredLevel)}%`;

            levelText.append(currentLevelText, requiredLevelText);

            card.append(
                heading,
                description,
                progressTrack,
                levelText
            );

            if (gapValue > 0) {
                addLearningResource(card, skillName);
            }
            analysisList.appendChild(card);
        });

    } catch (error) {
        console.error("Could not load skill analysis.");

        analysisList.innerHTML = `
            <div class="analysis-loading">
                <p>
                    Could not load your skill analysis.
                    Check the backend and try refreshing.
                </p>
            </div>
        `;
    }
}


// Run only on the Skill Analysis page.
if (document.getElementById("analysisList")) {
    loadSkillAnalysis();
}



// ======================================================
// ROADMAP PAGE
// ======================================================

async function loadRoadmapPage() {

    const user = getStoredUser();
    const userId = getUserId(user);

    const careerHeading =
        document.getElementById("roadmapCareer");

    const roadmapList =
        document.getElementById("roadmapPageList");

    if (!roadmapList) return;

    if (!userId) {
        window.location.href = "login.html";
        return;
    }

    roadmapList.innerHTML = `
        <div class="roadmap-page-loading">
            <span>✦</span>
            <p>Building your roadmap...</p>
        </div>
    `;

    try {

        // LOAD USER PROFILE

        const profile = await apiRequest(
            `/api/users/${userId}`
        );

        let careerId =
            profile.career?.careerId ??
            profile.careerId ??
            user.career?.careerId ??
            user.careerId;

        let careerName =
            profile.careerName ??
            profile.career?.careerName ??
            profile.career?.name ??
            user.careerName ??
            user.career?.careerName ??
            user.career?.name ??
            "";

        // RESOLVE CAREER NAME

        if (careerId && !careerName) {

            const careers = await apiRequest("/api/careers");

            if (Array.isArray(careers)) {

                const career = careers.find(item =>
                    Number(item.careerId ?? item.id) ===
                    Number(careerId)
                );

                careerName =
                    career?.careerName ??
                    career?.name ??
                    "";
            }
        }

        if (careerHeading) {
            careerHeading.textContent =
                careerName || "Your Learning Roadmap";
        }

        // CHECK CAREER ID

        if (!careerId) {

            roadmapList.textContent =
                "Choose your career to see your roadmap.";

            return;
        }

        // LOAD ASSESSMENT-BASED ROADMAP

        const roadmaps = await apiRequest(
            `/api/roadmaps?userId=${userId}&careerId=${careerId}`
        );

        if (!Array.isArray(roadmaps)) {
            throw new Error("Unexpected roadmap response.");
        }

        roadmapList.innerHTML = "";

        // EMPTY ROADMAP

        if (roadmaps.length === 0) {

            roadmapList.innerHTML = `
                <div class="roadmap-page-loading">
                    <span>✦</span>
                    <p>
                        No roadmap steps found yet.
                        Complete a skill assessment to generate your roadmap.
                    </p>
                </div>
            `;

            return;
        }

        // DISPLAY ROADMAP ITEMS

        roadmaps.forEach((item, index) => {

            const titleText =
                item.title ??
                item.roadmapTitle ??
                item.skill?.skillName ??
                `Learning Step ${index + 1}`;

            const descriptionText =
                item.learningResource ??
                item.description ??
                item.taskDescription ??
                "Work on this step to improve your skills.";

            const currentStatus =
                String(item.status ?? "").toUpperCase();

            // MAIN ROADMAP ROW

            const row = document.createElement("div");

            row.className = "roadmap-page-item";

            // NUMBER BOX

            const number = document.createElement("div");

            number.className = "roadmap-page-number";

            number.textContent =
                String(index + 1).padStart(2, "0");

            // TEXT CONTENT

            const content = document.createElement("div");

            content.className = "roadmap-page-content";

            const title = document.createElement("h3");

            title.textContent = titleText;

            const description = document.createElement("p");

            description.textContent = descriptionText;

            content.append(title, description);
            addLearningResource(content, item.skill?.skillName ?? titleText);

            // AUTOMATIC STATUS DISPLAY

            const status = document.createElement("span");

            status.className = "roadmap-status";

            if (currentStatus === "COMPLETED") {

                status.classList.add("completed");

                status.textContent = "Completed";

            } else if (currentStatus === "IN_PROGRESS") {

                status.classList.add("in-progress");

                status.textContent = "In progress";

            } else {

                status.textContent = "Status unavailable";
            }

            row.append(number, content, status);

            roadmapList.appendChild(row);
        });

    } catch (error) {

        console.error("Could not load roadmap.");

        if (careerHeading) {
            careerHeading.textContent =
                "Your Learning Roadmap";
        }

        roadmapList.innerHTML = `
            <div class="roadmap-page-loading">
                <span>✦</span>
                <p>
                    Could not load your roadmap.
                    Check the browser console and make sure Spring Boot is running.
                </p>
            </div>
        `;
    }
}

// Run only on roadmap.html

if (document.getElementById("roadmapPageList")) {
    loadRoadmapPage();
}
// ======================================================
// PROJECT RECOMMENDATIONS
// ======================================================

async function loadProjectRecommendations() {
    const user = getStoredUser();
    const userId = getUserId(user);

    if (!userId) {
        window.location.href = "login.html";
        return;
    }

    const container =
        document.getElementById("projectRecommendations") ||
        document.getElementById("projectsContainer") ||
        document.getElementById("projectList");

    if (!container) return;

    container.textContent = "Loading recommended projects...";

    try {
        const profile = await apiRequest(`/api/users/${userId}`);

        const careerId =
            profile.career?.careerId ??
            profile.careerId ??
            user.career?.careerId ??
            user.careerId;

        if (!careerId) {
            container.textContent =
                "Choose a career to see recommended projects.";
            return;
        }

        const projects = await apiRequest(
            `/api/projects/recommend?userId=${userId}&careerId=${careerId}`
        );

        container.innerHTML = "";

        if (!Array.isArray(projects)) {
            throw new Error("Invalid project response");
        }

        if (projects.length === 0) {
            container.textContent =
                "No project recommendations are available yet.";
            return;
        }

        const skillsWithReadings = new Set();
        projects.forEach(project => {
            const card = document.createElement("div");
            card.className = "project-card";

            // PROJECT NAME

            const title = document.createElement("h3");

            title.textContent =
                project.projectName ??
                project.title ??
                project.name ??
                "Recommended project";

            // PROJECT DESCRIPTION

            const description = document.createElement("p");

            description.textContent =
                project.projectDescription ??
                project.description ??
                "Build this project to strengthen your skills.";

            // RELATED SKILL

            const skill = document.createElement("span");
            skill.className = "project-skill";

            skill.textContent =
                "Skill: " +
                (project.skill?.skillName ?? "Not specified");

            // DIFFICULTY LEVEL

            const difficulty = document.createElement("span");
            difficulty.className = "project-difficulty";

            difficulty.textContent =
                "Difficulty: " +
                (project.difficulty ?? "Not specified");

            // PROJECT METADATA

            const meta = document.createElement("div");
            meta.className = "project-meta";

            meta.append(skill, difficulty);

            card.append(title, description, meta);
            const skillName = project.skill?.skillName;
            if (skillName && !skillsWithReadings.has(skillName)) {
                addLearningResource(card, skillName);
                skillsWithReadings.add(skillName);
            }

            // OPTIONAL PROJECT LINK

            if (project.url || project.projectUrl) {
                const link = document.createElement("a");

                link.href = project.url ?? project.projectUrl;
                link.textContent = "View project";
                link.target = "_blank";
                link.rel = "noopener noreferrer";

                card.appendChild(link);
            }

            container.appendChild(card);
        });

    } catch (error) {
        console.error("Could not load project recommendations.");

        container.textContent =
            "Could not load project recommendations.";
    }
}

if (
    document.getElementById("projectRecommendations") ||
    document.getElementById("projectsContainer") ||
    document.getElementById("projectList")
) {
    loadProjectRecommendations();
}

// ======================================================
// PAGE NAVIGATION
// ======================================================

document.querySelectorAll("[data-navigate]").forEach(element => {
    element.addEventListener("click", () => {
        const destination = element.dataset.navigate;

        if (destination) {
            window.location.href = destination;
        }
    });
});


// ======================================================
// AUTHENTICATION PROTECTION
// ======================================================

const protectedPages = [
    "dashboard.html",
    "assessment.html",
    "skill-analysis.html",
    "roadmap.html",
    "projects.html"
];

const currentPage =
    window.location.pathname.split("/").pop().toLowerCase();

if (protectedPages.includes(currentPage)) {
    const initialUserId = getUserId(getStoredUser());
    let timeout;
    function checkSession() {
        clearTimeout(timeout);
        const user = getStoredUser();
        const remaining = sessionRemaining(user);
        if (!remaining) {
            logout();
        } else if (getUserId(user) !== initialUserId) {
            window.location.replace("dashboard.html");
        } else {
            timeout = setTimeout(checkSession, Math.min(remaining, 3600000));
        }
    }
    checkSession();
    window.addEventListener("pageshow", checkSession);
    window.addEventListener("storage", checkSession);
}


// ======================================================
// DASHBOARD INITIALIZATION
// ======================================================

document.addEventListener("DOMContentLoaded", () => {
    if (document.getElementById("userName")) {
        loadDashboardData();
        window.addEventListener("pageshow", event => {
            if (event.persisted) loadDashboardData();
        });
    }
});

/* INTERACTIVE SPIDER */
(function () {
 function initSpider() {
  const icons = ["✦", "♡", "→", "✓"];
  document.querySelectorAll(".dashboard-stats .stat-icon").forEach((icon, i) => {
   if (icons[i]) icon.textContent = icons[i];
  });
  if (document.getElementById("interactiveSpider")) return;
  const spider = document.createElement("div");
  const rope = document.createElement("div");
  spider.id = "interactiveSpider";
  rope.id = "spiderRope";
  rope.setAttribute("aria-hidden", "true");
  spider.title = "Drag me! Double-click to reset.";
  document.body.append(rope, spider);
  const reduced = window.matchMedia("(prefers-reduced-motion: reduce)");
  const anchor = () => Math.max(20, window.innerWidth - 50);
  const restY = () => Math.min(130, Math.max(0, window.innerHeight - 40));
  let x = anchor() - 20, y = restY(), vx = 0, vy = 0;
  let pointer = null, ox = 0, oy = 0, frame = 0, last = 0, phase = 0;
  function draw() {
   spider.style.left = x + "px";
   spider.style.top = y + "px";
   const dx = x + 20 - anchor(), dy = y;
   rope.style.left = anchor() + "px";
   rope.style.height = Math.hypot(dx, dy) + "px";
   rope.style.transform = `rotate(${-Math.atan2(dx, dy)}rad)`;
  }
  function stop() { cancelAnimationFrame(frame); frame = 0; last = 0; }
  function reset() { stop(); pointer = null; phase = 0; x = anchor() - 20; y = restY(); vx = vy = 0; draw(); if (!reduced.matches) frame = requestAnimationFrame(tick); }
  function tick(now) {
   const dt = last ? Math.min((now-last)/1000, .025) : .016;
   last = now;
   phase += dt;
   const tx = anchor()-20 + 18*Math.sin(phase*1.5);
   const ty = Math.min(Math.max(0, innerHeight-40), restY() + Math.min(innerHeight*.42, 320)*(1-Math.cos(phase*.75))/2);
   vx += (45*(tx-x)-5*vx)*dt;
   vy += (45*(ty-y)-5*vy)*dt;
   x += vx*dt; y += vy*dt;
   const maxX = Math.max(0, innerWidth-40), maxY = Math.max(0, innerHeight-40);
   if (x<0 || x>maxX) { x=Math.max(0,Math.min(maxX,x)); vx*=-.45; }
   if (y<0 || y>maxY) { y=Math.max(0,Math.min(maxY,y)); vy*=-.45; }
   draw();
   frame=requestAnimationFrame(tick);
  }
  spider.addEventListener("pointerdown", e => {
   if (pointer !== null || e.button !== 0) return;
   stop(); pointer=e.pointerId; ox=e.clientX-x; oy=e.clientY-y;
   vx=vy=0; spider.setPointerCapture(pointer); e.preventDefault();
  });
  spider.addEventListener("pointermove", e => {
   if (e.pointerId !== pointer) return;
   x=Math.max(0,Math.min(Math.max(0,innerWidth-40),e.clientX-ox));
   y=Math.max(0,Math.min(Math.max(0,innerHeight-40),e.clientY-oy)); draw();
  });
  function release(e) {
   if (e.pointerId !== pointer) return;
   pointer=null;
   if (reduced.matches) reset(); else { last=0; frame=requestAnimationFrame(tick); }
  }
  ["pointerup","pointercancel","lostpointercapture"].forEach(event => spider.addEventListener(event,release));
  spider.addEventListener("dblclick", reset);
  window.addEventListener("resize", () => { pointer=null; reset(); });
  reduced.addEventListener("change", reset);
  reset();
 }
 if (document.readyState === "loading") document.addEventListener("DOMContentLoaded",initSpider);
 else initSpider();
})();
