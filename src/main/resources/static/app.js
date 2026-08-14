// Visual "slots" in the graph panel. Several backend node ids can map onto the
// same slot (e.g. both recommendation nodes light up the same "generate" dot) so
// the diagram stays readable regardless of which conditional branch fired.
const SLOTS = [
  { id: "fetchMarketData", label: "fetch market data" },
  { id: "analyzePortfolio", label: "analyze portfolio" },
  { id: "requestMoreInfo", label: "request more info" },
  { id: "assessRisk", label: "assess risk" },
  { id: "generate", label: "generate recommendation" },
  { id: "complianceCheck", label: "compliance check" },
  { id: "finalize", label: "finalize" },
];

const NODE_TO_SLOT = {
  fetchMarketData: "fetchMarketData",
  analyzePortfolio: "analyzePortfolio",
  requestMoreInfo: "requestMoreInfo",
  assessRisk: "assessRisk",
  generateRecommendation: "generate",
  generateConservativeRecommendation: "generate",
  complianceCheck: "complianceCheck",
  finalize: "finalize",
};

const seenCounts = {};

function buildGraphViz() {
  const viz = document.getElementById("graph-viz");
  viz.innerHTML = "";
  SLOTS.forEach((slot, i) => {
    const dot = document.createElement("div");
    dot.className = "node-dot";
    dot.id = "dot-" + slot.id;
    dot.title = slot.label;
    viz.appendChild(dot);
    if (i < SLOTS.length - 1) {
      const link = document.createElement("div");
      link.className = "node-link";
      link.id = "link-" + i;
      viz.appendChild(link);
    }
  });
}

function resetGraphViz() {
  Object.keys(seenCounts).forEach((k) => delete seenCounts[k]);
  document.querySelectorAll(".node-dot").forEach((d) => d.className = "node-dot");
  document.querySelectorAll(".node-link").forEach((l) => l.className = "node-link");
  document.getElementById("trace-log").innerHTML = "";
}

function markSlot(nodeId) {
  const slotId = NODE_TO_SLOT[nodeId] || nodeId;
  seenCounts[slotId] = (seenCounts[slotId] || 0) + 1;
  const isRetry = seenCounts[slotId] > 1;

  // demote any currently "active" dot to "done"
  document.querySelectorAll(".node-dot.active").forEach((d) => {
    d.classList.remove("active");
    d.classList.add("done");
  });

  const dot = document.getElementById("dot-" + slotId);
  if (dot) {
    dot.classList.remove("done");
    dot.classList.add(isRetry ? "retry" : "active");
  }

  const slotIndex = SLOTS.findIndex((s) => s.id === slotId);
  if (slotIndex > 0) {
    const link = document.getElementById("link-" + (slotIndex - 1));
    if (link) link.classList.add("done");
  }

  return isRetry;
}

function appendTraceLine(message, isRetry) {
  const log = document.getElementById("trace-log");
  document.querySelectorAll("#trace-log li.current").forEach((li) => li.classList.remove("current"));
  const li = document.createElement("li");
  li.textContent = message;
  li.className = isRetry ? "retry" : "current";
  log.appendChild(li);
  log.scrollTop = log.scrollHeight;
}

function addMessage(text, cls) {
  const messages = document.getElementById("messages");
  const div = document.createElement("div");
  div.className = "msg " + cls;
  const p = document.createElement("p");
  p.textContent = text;
  div.appendChild(p);
  messages.appendChild(div);
  messages.scrollTop = messages.scrollHeight;
  return div;
}

// Fields the backend's requestMoreInfo/analyzePortfolio nodes understand, with enough
// metadata to render a plain input for each one when the graph reports it missing.
const FIELD_META = {
  totalValueUsd: { label: "Total portfolio value (USD)", type: "number" },
  age: { label: "Your age", type: "number" },
  targetRetirementAge: { label: "Target retirement age", type: "number" },
  declaredRiskProfile: {
    label: "Declared risk profile", type: "select",
    options: ["conservative", "moderate", "aggressive"],
  },
  holdingsPercent: { label: "Allocation % (US stocks / Intl stocks / Bonds / Cash)", type: "holdings" },
};

// blank fields get left out entirely (not defaulted here) so the backend can
// actually detect them as missing and ask for them
function currentPortfolio() {
  const portfolio = { owner: "Demo User" };

  const total = document.getElementById("pf-total").value;
  if (total !== "") portfolio.totalValueUsd = Number(total);

  const age = document.getElementById("pf-age").value;
  if (age !== "") portfolio.age = Number(age);

  const retire = document.getElementById("pf-retire").value;
  if (retire !== "") portfolio.targetRetirementAge = Number(retire);

  const us = document.getElementById("pf-us").value;
  const intl = document.getElementById("pf-intl").value;
  const bonds = document.getElementById("pf-bonds").value;
  const cash = document.getElementById("pf-cash").value;
  if ([us, intl, bonds, cash].every((v) => v !== "")) {
    portfolio.holdingsPercent = {
      US_STOCKS_ETF: Number(us),
      INTL_STOCKS_ETF: Number(intl),
      BONDS_ETF: Number(bonds),
      CASH: Number(cash),
    };
  }

  return portfolio;
}

async function loadSamplePortfolio() {
  try {
    const res = await fetch("/api/portfolio");
    const data = await res.json();
    const p = data.portfolio;
    document.getElementById("pf-total").value = p.totalValueUsd;
    document.getElementById("pf-age").value = p.age;
    document.getElementById("pf-retire").value = p.targetRetirementAge;
    document.getElementById("pf-risk").value = "moderate";
    document.getElementById("pf-us").value = p.holdingsPercent.US_STOCKS_ETF;
    document.getElementById("pf-intl").value = p.holdingsPercent.INTL_STOCKS_ETF;
    document.getElementById("pf-bonds").value = p.holdingsPercent.BONDS_ETF;
    document.getElementById("pf-cash").value = p.holdingsPercent.CASH;
    document.getElementById("question").placeholder = data.suggestedQuestion;
  } catch (e) {
    console.error("Could not load sample portfolio", e);
  }
}

// shared between the initial /chat/stream call and any /chat/resume calls after it
function attachStreamHandlers(source, thinking) {
  const sendBtn = document.getElementById("send-btn");
  const GENERATION_NODES = new Set(["generateRecommendation", "generateConservativeRecommendation"]);

  let bubble = null;
  let expectingFreshDraft = true;

  source.addEventListener("trace", (evt) => {
    const data = JSON.parse(evt.data);
    const isRetry = markSlot(data.node);
    appendTraceLine(data.message, isRetry);
    if (GENERATION_NODES.has(data.node)) {
      // if compliance rejects this and it retries, start a new bubble instead of
      // appending onto the rejected draft
      expectingFreshDraft = true;
    }
  });

  source.addEventListener("token", (evt) => {
    const data = JSON.parse(evt.data);
    if (!bubble) {
      thinking.remove();
      bubble = addMessage("", "msg-assistant");
    }
    if (expectingFreshDraft) {
      bubble.querySelector("p").textContent = "";
      expectingFreshDraft = false;
    }
    bubble.querySelector("p").textContent += data.token;
    const messages = document.getElementById("messages");
    messages.scrollTop = messages.scrollHeight;
  });

  source.addEventListener("needInfo", (evt) => {
    const data = JSON.parse(evt.data);
    thinking.remove();
    source.close();
    renderMissingInfoForm(data.threadId, data.missingFields);
    sendBtn.disabled = false;
  });

  source.addEventListener("final", (evt) => {
    const data = JSON.parse(evt.data);
    thinking.remove();
    // final answer wins over whatever streamed in - finalize() sometimes tacks on
    // a compliance caveat that was never part of the streamed tokens
    if (bubble) {
      bubble.querySelector("p").textContent = data.answer;
    } else {
      addMessage(data.answer, "msg-assistant");
    }
    document.querySelectorAll(".node-dot.active").forEach((d) => {
      d.classList.remove("active");
      d.classList.add("done");
    });
    source.close();
    sendBtn.disabled = false;
  });

  source.addEventListener("error", (evt) => {
    thinking.remove();
    let message = "Something went wrong talking to the model. Please try again.";
    try {
      if (evt.data) message = JSON.parse(evt.data).message || message;
    } catch (_) { /* connection-level error with no payload */ }
    addMessage(message, "msg-error");
    source.close();
    sendBtn.disabled = false;
  });
}

function askQuestion(question) {
  const sendBtn = document.getElementById("send-btn");
  sendBtn.disabled = true;
  resetGraphViz();
  addMessage(question, "msg-user");
  const thinking = addMessage("Working through the agent graph…", "msg-system");

  const params = new URLSearchParams({
    question,
    portfolioJson: JSON.stringify(currentPortfolio()),
    riskProfile: document.getElementById("pf-risk").value,
  });

  const source = new EventSource("/api/chat/stream?" + params.toString());
  attachStreamHandlers(source, thinking);
}

// one input per missing field; submit resumes the same graph run via /chat/resume
function renderMissingInfoForm(threadId, missingFields) {
  const bubble = addMessage("", "msg-needinfo");
  bubble.querySelector("p").textContent =
      "I need a bit more information before I can answer:";

  const fieldsWrap = document.createElement("div");
  fieldsWrap.className = "needinfo-fields";

  const inputs = {};
  missingFields.forEach((field) => {
    const meta = FIELD_META[field];
    if (!meta) return; // unknown field name -- skip rather than render a broken input

    if (meta.type === "holdings") {
      const grid = document.createElement("div");
      grid.className = "allocation-grid";
      const parts = [
        ["US_STOCKS_ETF", "US stocks %"],
        ["INTL_STOCKS_ETF", "Intl stocks %"],
        ["BONDS_ETF", "Bonds %"],
        ["CASH", "Cash %"],
      ];
      const holdingInputs = {};
      parts.forEach(([key, label]) => {
        const wrap = document.createElement("label");
        wrap.className = "field small";
        wrap.innerHTML = `<span>${label}</span>`;
        const input = document.createElement("input");
        input.type = "number";
        input.min = "0";
        input.max = "100";
        wrap.appendChild(input);
        grid.appendChild(wrap);
        holdingInputs[key] = input;
      });
      fieldsWrap.appendChild(grid);
      inputs[field] = { type: "holdings", holdingInputs };
      return;
    }

    const wrap = document.createElement("label");
    wrap.className = "field";
    wrap.innerHTML = `<span>${meta.label}</span>`;

    if (meta.type === "select") {
      const select = document.createElement("select");
      meta.options.forEach((opt) => {
        const option = document.createElement("option");
        option.value = opt;
        option.textContent = opt;
        select.appendChild(option);
      });
      wrap.appendChild(select);
      inputs[field] = { type: "select", element: select };
    } else {
      const input = document.createElement("input");
      input.type = "number";
      wrap.appendChild(input);
      inputs[field] = { type: "number", element: input };
    }
    fieldsWrap.appendChild(wrap);
  });

  const errorMsg = document.createElement("p");
  errorMsg.className = "needinfo-error";
  errorMsg.style.display = "none";

  const submitBtn = document.createElement("button");
  submitBtn.type = "button";
  submitBtn.textContent = "Submit answers";
  submitBtn.addEventListener("click", () => {
    // don't let a blank field silently become a fabricated 0
    const blankLabels = [];
    Object.entries(inputs).forEach(([field, entry]) => {
      if (entry.type === "holdings") {
        const blank = Object.values(entry.holdingInputs).some((el) => el.value === "");
        if (blank) blankLabels.push(FIELD_META[field].label);
      } else if (entry.element.value === "") {
        blankLabels.push(FIELD_META[field].label);
      }
    });
    if (blankLabels.length > 0) {
      errorMsg.textContent = "Please fill in: " + blankLabels.join(", ");
      errorMsg.style.display = "block";
      return;
    }
    errorMsg.style.display = "none";

    const answers = {};
    Object.entries(inputs).forEach(([field, entry]) => {
      if (entry.type === "holdings") {
        answers[field] = {
          US_STOCKS_ETF: Number(entry.holdingInputs.US_STOCKS_ETF.value),
          INTL_STOCKS_ETF: Number(entry.holdingInputs.INTL_STOCKS_ETF.value),
          BONDS_ETF: Number(entry.holdingInputs.BONDS_ETF.value),
          CASH: Number(entry.holdingInputs.CASH.value),
        };
      } else if (entry.type === "number") {
        answers[field] = Number(entry.element.value);
      } else {
        answers[field] = entry.element.value;
      }
    });
    submitBtn.disabled = true;
    resumeWithAnswers(threadId, answers);
  });

  fieldsWrap.appendChild(submitBtn);
  fieldsWrap.appendChild(errorMsg);
  bubble.appendChild(fieldsWrap);
}

function resumeWithAnswers(threadId, answers) {
  const sendBtn = document.getElementById("send-btn");
  sendBtn.disabled = true;
  const thinking = addMessage("Continuing with your answers…", "msg-system");

  const params = new URLSearchParams({
    threadId,
    answersJson: JSON.stringify(answers),
  });

  const source = new EventSource("/api/chat/resume?" + params.toString());
  attachStreamHandlers(source, thinking);
}

document.getElementById("chat-form").addEventListener("submit", (e) => {
  e.preventDefault();
  const textarea = document.getElementById("question");
  const question = textarea.value.trim() || textarea.placeholder;
  textarea.value = "";
  askQuestion(question);
});

buildGraphViz();
loadSamplePortfolio();
