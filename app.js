(() => {
  // Theme toggle
  document.getElementById('themeToggle')?.addEventListener('click', () => {
    const next = document.documentElement.dataset.theme === 'dark' ? 'light' : 'dark';
    document.documentElement.dataset.theme = next;
  });

  // Live in-browser Indian Bank SMS Parser (mirrors Kharcha's real regex approach)
  const SAMPLES = {
    swiggy: 'Sent Rs.428.00 From HDFC Bank A/C *4821 To SWIGGY On 24/12/26 Ref 429182736455 Not You? Call 18002586161/SMS BLOCK UPI to 7308080808',
    salary: 'Update! INR 85,000.00 deposited in HDFC Bank A/c XX4821 on 01-DEC-26 for NEFT Cr-CITI0000001-ACME TECHNOLOGIES-SALARY-CITIN5203.Avl bal INR 94,210.00.',
    netflix: 'Your account has been debited with Rs 649.00 towards Netflix Entertainment Ser for AutoPay MERCHANTMANDATE. RRN 618293041526. Avl Bal Rs 38,412.00-ICICI Bank',
    sbi: 'Dear UPI user A/C X7710 debited by 265.0 on date 28Dec26 trf to BLINKIT Refno 582910443120. If not u? call 1800111109. -SBI',
    otp: '842910 is your OTP for transaction of Rs.1,499.00 at Amazon. Do not share this OTP with anyone. -HDFC Bank',
  };

  const CAT_RULES = [
    { re: /swiggy|zomato|chai|restaurant|cafe|dominos|kfc/i, label: 'Food & dining', color: '#E3713A' },
    { re: /blinkit|zepto|dmart|bigbasket|instamart|grocery/i, label: 'Groceries', color: '#2E9E6A' },
    { re: /amazon|myntra|flipkart|ajio/i, label: 'Shopping', color: '#2F6BDE' },
    { re: /uber|ola|rapido|irctc|metro/i, label: 'Transport', color: '#C99A12' },
    { re: /netflix|spotify|bookmyshow|prime|hotstar/i, label: 'Entertainment', color: '#D9467A' },
    { re: /nobroker|rent|housing/i, label: 'Rent & housing', color: '#6A48B8' },
    { re: /groww|zerodha|sip|mutual fund/i, label: 'Investments', color: '#1F7A8C' },
    { re: /salary|neft cr/i, label: 'Salary', color: '#0A7A53' },
    { re: /jio|airtel|vodafone|broadband/i, label: 'Mobile & internet', color: '#0E8FA8' },
    { re: /iocl|indian oil|hpcl|bpcl|petrol|fuel/i, label: 'Fuel', color: '#A8551E' },
  ];

  const BANKS = [
    [/hdfc/i, 'HDFC'], [/icici/i, 'ICICI'], [/sbi/i, 'SBI'], [/axis/i, 'Axis'],
    [/kotak/i, 'Kotak'], [/pnb/i, 'PNB'], [/baroda|\bbob\b/i, 'Bank of Baroda'],
    [/canara/i, 'Canara'], [/idfc/i, 'IDFC First'], [/indusind/i, 'IndusInd'],
  ];

  function parseSms(raw) {
    const text = (raw || '').trim();
    if (!text) return { ignored: 'Paste or pick a bank SMS above.' };
    if (/\botp\b|one time password|do not share|cashback up to|offer\b|failed\b|declined\b/i.test(text)) {
      return { ignored: /\botp\b|one time password/i.test(text) ? 'OTP discarded — never stored.' : 'Promo or failed alert discarded — never stored.' };
    }
    const amtMatch = text.match(/(?:rs\.?|inr|₹)\s*([\d,]+(?:\.\d{1,2})?)|debited by\s*([\d,]+(?:\.\d{1,2})?)/i);
    if (!amtMatch) return { ignored: 'No INR amount detected in this message.' };
    const amtStr = (amtMatch[1] || amtMatch[2]).replace(/,/g, '');
    const amt = parseFloat(amtStr);
    const isCredit = /\bdeposited\b|\bcredited\b|\breceived\b|\brefund\b/i.test(text);
    const bankHit = BANKS.find(([re]) => re.test(text));
    const bank = bankHit ? bankHit[1] : 'Bank';
    const acctMatch = text.match(/(?:a\/c|acc|account|card)[\s:*xX-]*(\d{4})/i);
    const last4 = acctMatch ? `*${acctMatch[1]}` : '';
    const balMatch = text.match(/(?:avl\s*bal|available balance|bal)[:\s]*(?:rs\.?|inr|₹)\s*([\d,]+(?:\.\d{1,2})?)/i);
    const channel = /autopay|mandate/i.test(text) ? 'Auto-debit' : /upi|ref\s*\d|refno/i.test(text) ? 'UPI' : /card/i.test(text) ? 'Card' : /neft|imps|rtgs/i.test(text) ? 'Bank transfer' : 'Bank';

    let payee = '';
    const toMatch = text.match(/(?:\bto\b|\btowards\b|\btrf to\b)\s+([A-Za-z0-9 &.-]{2,32}?)(?=\s+(?:on|for|ref|refno|via|not you|date)\b|[.,]|$)/i);
    if (toMatch) payee = toMatch[1].trim();
    else if (/salary/i.test(text)) payee = 'Acme Technologies · Salary';
    else payee = isCredit ? 'Credit deposit' : 'Merchant payment';

    const nicePayee = payee
      .toLowerCase()
      .replace(/\b\w/g, (c) => c.toUpperCase())
      .replace(/\s+Ser$/, '');

    const cat = CAT_RULES.find((r) => r.re.test(text)) || { label: isCredit ? 'Income' : 'Other', color: isCredit ? '#0A7A53' : '#7A827D' };
    return {
      amt,
      isCredit,
      payee: nicePayee,
      bank,
      last4,
      channel,
      bal: balMatch ? balMatch[1] : null,
      cat,
    };
  }

  function formatINR(num) {
    return '₹' + Number(num).toLocaleString('en-IN', { maximumFractionDigits: num % 1 === 0 ? 0 : 2 });
  }

  const smsInput = document.getElementById('smsInput');
  const parsedOut = document.getElementById('parsedOut');
  const parserStatusText = document.getElementById('parserStatusText');

  function renderParsed() {
    const res = parseSms(smsInput.value);
    if (res.ignored) {
      parserStatusText.textContent = 'Filtered out locally';
      parsedOut.innerHTML = `<div class="parsed-ignored"><span>●</span><span>${res.ignored}</span></div>`;
      return;
    }
    parserStatusText.textContent = 'Parsed locally · 0 bytes sent';
    const sign = res.isCredit ? '+' : '−';
    parsedOut.innerHTML = `
      <div class="parsed-row">
        <span class="parsed-title">${res.payee}</span>
        <span class="parsed-amt ${res.isCredit ? 'credit' : ''}">${sign}${formatINR(res.amt)}</span>
      </div>
      <div class="parsed-tags">
        <span class="p-tag cat" style="--cat-color:${res.cat.color}">${res.cat.label}</span>
        <span class="p-tag">${res.bank}${res.last4 ? ' ' + res.last4 : ''}</span>
        <span class="p-tag">${res.channel}</span>
        ${res.bal ? `<span class="p-tag">Bal ₹${res.bal}</span>` : ''}
      </div>
    `;
  }

  smsInput.value = SAMPLES.swiggy;
  renderParsed();
  smsInput.addEventListener('input', renderParsed);

  document.querySelectorAll('.sample-chip').forEach((chip) => {
    chip.addEventListener('click', () => {
      document.querySelectorAll('.sample-chip').forEach((c) => c.classList.toggle('active', c === chip));
      smsInput.value = SAMPLES[chip.dataset.sample] || '';
      renderParsed();
    });
  });

  // Pinned Scroll Pipeline (3 stages)
  const pipelineChapter = document.getElementById('pipeline');
  const stageTabs = Array.from(document.querySelectorAll('.stage-tab'));
  const stagePanels = Array.from(document.querySelectorAll('[data-stage-panel]'));
  const stageBar = document.getElementById('stageBar');
  const balanceLine = document.getElementById('balanceLine');

  let currentStage = -1;
  function setStage(idx) {
    if (idx === currentStage) return;
    currentStage = idx;
    stageTabs.forEach((t, i) => {
      t.classList.toggle('active', i === idx);
      t.setAttribute('aria-selected', i === idx ? 'true' : 'false');
    });
    stagePanels.forEach((p, i) => p.classList.toggle('active', i === idx));
    stageBar.style.width = `${((idx + 1) / 3) * 100}%`;
    if (idx === 2 && balanceLine) {
      balanceLine.style.strokeDashoffset = '560';
      requestAnimationFrame(() => {
        balanceLine.style.strokeDashoffset = '0';
      });
    }
  }
  setStage(0);
  stageTabs.forEach((tab) => {
    tab.addEventListener('click', () => setStage(Number(tab.dataset.stage)));
  });

  // Scroll line + pipeline scrub
  const scrollLine = document.getElementById('scrollLine');
  let ticking = false;
  function onScroll() {
    if (ticking) return;
    ticking = true;
    requestAnimationFrame(() => {
      const y = window.scrollY;
      const docH = Math.max(1, document.documentElement.scrollHeight - window.innerHeight);
      scrollLine.style.width = `${Math.min(100, (y / docH) * 100)}%`;

      if (pipelineChapter && window.innerWidth > 820) {
        const rect = pipelineChapter.getBoundingClientRect();
        const scrollable = rect.height - window.innerHeight;
        if (scrollable > 0) {
          const p = Math.max(0, Math.min(1, -rect.top / scrollable));
          if (p >= -0.02 && p <= 1.02) {
            const idx = p < 0.34 ? 0 : p < 0.68 ? 1 : 2;
            setStage(idx);
          }
        }
      }
      ticking = false;
    });
  }
  window.addEventListener('scroll', onScroll, { passive: true });

  // Interactive Monthly Ledger (synthetic sample data modeled on DemoData.kt)
  const MONTHS = {
    sep: {
      income: 85000, spent: 44120,
      cats: [
        { name: 'Rent & housing', amt: 18000, color: '#6A48B8' },
        { name: 'Food & dining', amt: 8420, color: '#E3713A' },
        { name: 'Groceries', amt: 6200, color: '#2E9E6A' },
        { name: 'Investments', amt: 5000, color: '#1F7A8C' },
        { name: 'Transport', amt: 3150, color: '#C99A12' },
        { name: 'Bills & entertainment', amt: 3350, color: '#D9467A' },
      ],
    },
    oct: {
      income: 85000, spent: 51380,
      cats: [
        { name: 'Rent & housing', amt: 18000, color: '#6A48B8' },
        { name: 'Shopping', amt: 11200, color: '#2F6BDE' },
        { name: 'Food & dining', amt: 7850, color: '#E3713A' },
        { name: 'Groceries', amt: 5900, color: '#2E9E6A' },
        { name: 'Investments', amt: 5000, color: '#1F7A8C' },
        { name: 'Transport', amt: 3430, color: '#C99A12' },
      ],
    },
    nov: {
      income: 85000, spent: 46250,
      cats: [
        { name: 'Rent & housing', amt: 18000, color: '#6A48B8' },
        { name: 'Food & dining', amt: 9120, color: '#E3713A' },
        { name: 'Groceries', amt: 6830, color: '#2E9E6A' },
        { name: 'Investments', amt: 5000, color: '#1F7A8C' },
        { name: 'Fuel', amt: 3800, color: '#A8551E' },
        { name: 'Transport', amt: 3500, color: '#C99A12' },
      ],
    },
    dec: {
      income: 85000, spent: 48920,
      cats: [
        { name: 'Rent & housing', amt: 18000, color: '#6A48B8' },
        { name: 'Food & dining', amt: 9640, color: '#E3713A' },
        { name: 'Groceries', amt: 7180, color: '#2E9E6A' },
        { name: 'Shopping', amt: 5900, color: '#2F6BDE' },
        { name: 'Investments', amt: 5000, color: '#1F7A8C' },
        { name: 'Transport', amt: 3200, color: '#C99A12' },
      ],
    },
  };

  function renderMonth(key) {
    const m = MONTHS[key];
    document.getElementById('mIncome').textContent = formatINR(m.income);
    document.getElementById('mSpent').textContent = formatINR(m.spent);
    document.getElementById('mSaved').textContent = formatINR(m.income - m.spent);
    const maxAmt = Math.max(...m.cats.map((c) => c.amt));
    document.getElementById('catList').innerHTML = m.cats
      .map(
        (c) => `
      <div>
        <div class="cat-item-top">
          <span class="cat-item-name"><span class="cat-dot" style="background:${c.color}"></span>${c.name}</span>
          <span class="num">${formatINR(c.amt)}</span>
        </div>
        <div class="cat-bar-track">
          <div class="cat-bar-fill" style="width:${Math.round((c.amt / maxAmt) * 100)}%;background:${c.color}"></div>
        </div>
      </div>`
      )
      .join('');
  }
  renderMonth('dec');
  document.querySelectorAll('.month-btn').forEach((btn) => {
    btn.addEventListener('click', () => {
      document.querySelectorAll('.month-btn').forEach((b) => b.classList.toggle('active', b === btn));
      renderMonth(btn.dataset.month);
    });
  });

  // 7x6 UPI Spend Heatmap (sample intensity values)
  const DAYS = ['Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat', 'Sun'];
  const BUCKETS = ['0–4h', '4–8h', '8–12h', '12–16h', '16–20h', '20–24h'];
  const HEAT = [
    [0, 120, 420, 680, 940, 610],
    [40, 90, 510, 820, 760, 490],
    [0, 150, 390, 610, 1120, 540],
    [90, 80, 480, 740, 890, 720],
    [180, 110, 620, 980, 1680, 1420],
    [320, 210, 890, 1540, 2120, 1890],
    [240, 190, 780, 1320, 1640, 1210],
  ];
  const maxHeat = Math.max(...HEAT.flat());
  const heatReadout = document.getElementById('heatReadout');
  const heatmapGrid = document.getElementById('heatmapGrid');

  heatmapGrid.innerHTML = HEAT.map((row, r) => {
    const cells = row
      .map((val, c) => {
        const alpha = val === 0 ? 0.08 : 0.16 + (val / maxHeat) * 0.84;
        return `<button type="button" class="heat-cell" style="background:rgba(var(--accent-rgb),${alpha.toFixed(2)})" data-label="${DAYS[r]} ${BUCKETS[c]} · ${formatINR(val)}" aria-label="${DAYS[r]} ${BUCKETS[c]} ${formatINR(val)}"></button>`;
      })
      .join('');
    return `<div class="heat-row"><span class="heat-day">${DAYS[r]}</span>${cells}</div>`;
  }).join('');

  heatmapGrid.addEventListener('mouseover', (e) => {
    if (e.target.classList.contains('heat-cell')) {
      heatReadout.textContent = e.target.dataset.label;
    }
  });
  heatmapGrid.addEventListener('focusin', (e) => {
    if (e.target.classList.contains('heat-cell')) {
      heatReadout.textContent = e.target.dataset.label;
    }
  });

  // Exact banks & payment apps from BankRegistry.kt & NotificationParser.kt
  const INSTITUTIONS = [
    // UPI & Wallets
    ['Google Pay', 'upi'], ['PhonePe', 'upi'], ['Paytm', 'upi'], ['BHIM', 'upi'],
    ['CRED', 'upi'], ['Amazon Pay', 'upi'], ['super.money', 'upi'], ['Navi', 'upi'],
    ['MobiKwik', 'upi'], ['Freecharge', 'upi'], ['Airtel Thanks', 'upi'], ['FamPay', 'upi'],
    ['PayZapp', 'upi'],
    // Major Banks
    ['HDFC Bank', 'bank'], ['SBI', 'bank'], ['ICICI Bank', 'bank'], ['Axis Bank', 'bank'],
    ['Kotak Mahindra', 'bank'], ['PNB', 'bank'], ['Bank of Baroda', 'bank'], ['Canara Bank', 'bank'],
    ['Union Bank', 'bank'], ['IDFC First', 'bank'], ['IndusInd', 'bank'], ['Yes Bank', 'bank'],
    ['Federal Bank', 'bank'], ['AU Bank', 'bank'], ['Indian Bank', 'bank'], ['Central Bank', 'bank'],
    ['Bank of India', 'bank'], ['IOB', 'bank'], ['UCO Bank', 'bank'], ['Bank of Maharashtra', 'bank'],
    ['RBL Bank', 'bank'], ['IDBI', 'bank'], ['South Indian Bank', 'bank'], ['Karnataka Bank', 'bank'],
    ['KVB', 'bank'], ['City Union', 'bank'], ['J&K Bank', 'bank'], ['DBS', 'bank'],
    ['Equitas', 'bank'], ['Ujjivan', 'bank'], ['IPPB', 'bank'],
    // Cards & Neobanks
    ['SBI Card', 'neo'], ['BOBCARD', 'neo'], ['OneCard', 'neo'], ['slice', 'neo'],
    ['Jupiter', 'neo'], ['Fi', 'neo'], ['Amex', 'neo'], ['HSBC', 'neo'],
    ['Standard Chartered', 'neo'], ['Citi', 'neo'],
  ];

  const bankWall = document.getElementById('bankWall');
  function renderBanks(filter) {
    const items = filter === 'all' ? INSTITUTIONS : INSTITUTIONS.filter(([, k]) => k === filter);
    bankWall.innerHTML = items
      .map(([name, kind]) => {
        const tag = kind === 'upi' ? 'UPI' : kind === 'neo' ? 'Card/Neo' : '';
        return `<span class="bank-pill">${name}${tag ? `<span class="bank-kind">${tag}</span>` : ''}</span>`;
      })
      .join('');
  }
  renderBanks('all');
  document.querySelectorAll('.filter-btn').forEach((btn) => {
    btn.addEventListener('click', () => {
      document.querySelectorAll('.filter-btn').forEach((b) => {
        b.classList.toggle('active', b === btn);
        b.setAttribute('aria-selected', b === btn ? 'true' : 'false');
      });
      renderBanks(btn.dataset.filter);
    });
  });

  // Copy build command
  document.getElementById('copyBuildBtn')?.addEventListener('click', async (e) => {
    const cmd = 'git clone https://github.com/himanshudev28/kharcha.git\ncd kharcha\n./gradlew :app:testDebugUnitTest :app:assembleRelease';
    try {
      await navigator.clipboard.writeText(cmd);
      e.target.textContent = 'Copied';
      setTimeout(() => { e.target.textContent = 'Copy'; }, 1400);
    } catch {
      e.target.textContent = 'Select text';
    }
  });
})();
