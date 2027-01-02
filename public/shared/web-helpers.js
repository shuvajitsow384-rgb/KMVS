// Pure, dependency-free helpers shared by Shop & Khata web pages (fully unit-testable in Node)

export const VPA_REGEX = /^[a-zA-Z0-9._-]{2,256}@[a-zA-Z]{2,64}$/;
export const PLACEHOLDER_VPAS = new Set([
  "kalimatastore@upi",
  "store@upi",
  "example@upi",
  "test@upi",
  "yourupi@upi"
]);

// Curated Banglish / Bengali / English grocery alias clusters for instant client-side search
const GROCERY_ALIAS_GROUPS = [
  ["alu", "aloo", "potato", "আলু"],
  ["chini", "cheeni", "sugar", "চিনি"],
  ["tel", "oil", "mustard oil", "sorisha", "sorshe", "তেল", "সরিষার তেল"],
  ["chal", "chaal", "rice", "chawal", "চাল", "চাউল"],
  ["dal", "daal", "lentil", "masoor", "moong", "ডাল", "মসুর", "মুগ"],
  ["ata", "atta", "flour", "wheat", "আটা"],
  ["moida", "maida", "ময়দা"],
  ["nun", "noon", "lobon", "namak", "salt", "নুন", "লবণ"],
  ["peaj", "peyaj", "piyaj", "pyaj", "onion", "পেঁয়াজ", "পিয়াজ"],
  ["rosun", "rashun", "lahsun", "garlic", "রসুন"],
  ["ada", "adrak", "ginger", "আদা"],
  ["saban", "sabun", "soap", "সাবান"],
  ["dudh", "doodh", "milk", "দুধ"],
  ["dim", "deem", "anda", "egg", "ডিম"],
  ["cha", "chai", "tea", "চা", "চাপাতা"],
  ["kofi", "coffee", "কফি"],
  ["biskut", "biskoot", "biscuit", "cookies", "বিস্কুট"],
  ["mosla", "masala", "spice", "মসলা", "মশলা"],
  ["holud", "haldi", "turmeric", "হলুদ"],
  ["lonka", "lanka", "mirch", "chilli", "chili", "লঙ্কা", "মরিচ"],
  ["jira", "jeera", "cumin", "জিরা", "জিরে"],
  ["ghee", "ghi", "ঘি"],
  ["gur", "goor", "jaggery", "গুড়"],
  ["muri", "puffed rice", "মুড়ি"],
  ["chire", "chira", "poha", "চিঁড়ে", "চিড়া"],
  ["suji", "sooji", "semolina", "সুজি"],
  ["beson", "besan", "gram flour", "বেসন"],
  ["shampoo", "শ্যাম্পু"],
  ["paste", "toothpaste", "brush", "টুথপেস্ট"],
  ["surf", "detergent", "washing", "ডিটারজেন্ট", "সার্ফ"],
  ["maggi", "noodles", "chowmein", "নুডলস", "ম্যাগি"],
  ["chanachur", "bhujia", "namkeen", "snacks", "চানাচুর"],
  ["badam", "peanut", "nut", "বাদাম"],
  ["khejoor", "khejur", "dates", "খেজুর"],
  ["kismis", "kishmish", "raisin", "কিশমিশ"],
  ["dhoop", "agarbatti", "incense", "ধূপ", "ধূপকাঠি"]
];

const ALIAS_LOOKUP = (() => {
  const map = new Map();
  for (const group of GROCERY_ALIAS_GROUPS) {
    const normalized = group.map((w) => w.toLowerCase());
    for (const term of normalized) {
      if (!map.has(term)) map.set(term, new Set());
      for (const peer of normalized) {
        map.get(term).add(peer);
      }
    }
  }
  return map;
})();

export function expandGrocerySearchTerms(rawQuery) {
  const cleaned = String(rawQuery || "").trim().toLowerCase();
  if (!cleaned) return [];
  const tokens = cleaned.split(/\s+/).filter(Boolean);
  return tokens.map((token) => {
    const variants = new Set([token]);
    const exact = ALIAS_LOOKUP.get(token);
    if (exact) {
      exact.forEach((v) => variants.add(v));
    } else if (token.length >= 3) {
      for (const [key, peers] of ALIAS_LOOKUP.entries()) {
        if (key.startsWith(token)) {
          peers.forEach((v) => variants.add(v));
        }
      }
    }
    return Array.from(variants);
  });
}

export function matchesProductSearch(product, rawQuery) {
  const groups = expandGrocerySearchTerms(rawQuery);
  if (groups.length === 0) return true;
  const haystack = [
    product?.nameEn,
    product?.nameBn,
    product?.category,
    product?.barcode,
    product?.sku,
    product?.brand
  ]
    .filter(Boolean)
    .join(" ")
    .toLowerCase();
  return groups.every((variants) => variants.some((v) => haystack.includes(v)));
}

export function normalizeWhatsAppDigits(rawPhone) {
  const digits = String(rawPhone || "").replace(/\D+/g, "");
  if (digits.length === 10) return `91${digits}`;
  if (digits.length === 11 && digits.startsWith("0")) return `91${digits.slice(1)}`;
  if (digits.length >= 11 && digits.length <= 15) return digits;
  return "";
}

export function buildWhatsAppShareUrl(rawPhone, messageText) {
  const phone = normalizeWhatsAppDigits(rawPhone);
  const encoded = encodeURIComponent(String(messageText || "").trim());
  if (phone) return `https://wa.me/${phone}?text=${encoded}`;
  return `https://wa.me/?text=${encoded}`;
}

function toBnDigitsLocal(str) {
  const bn = ["০", "১", "২", "৩", "৪", "৫", "৬", "৭", "৮", "৯"];
  return String(str).replace(/\d/g, (d) => bn[Number(d)]);
}

function fmtRupees(val, lang = "en") {
  const num = Number.isFinite(Number(val)) ? Math.max(0, Number(val)) : 0;
  const formatted = num.toLocaleString("en-IN", { minimumFractionDigits: 2, maximumFractionDigits: 2 });
  return `₹${lang === "bn" ? toBnDigitsLocal(formatted) : formatted}`;
}

export function buildShopCartWhatsAppText({
  storeName = "KMVS Store",
  items = [],
  subtotal = 0,
  deliveryFee = 0,
  total = 0,
  savings = 0,
  orderRef = "",
  fulfillment = "",
  lang = "en",
  shopUrl = ""
} = {}) {
  const isBn = lang === "bn";
  const lines = [];
  lines.push(isBn ? `🛒 *${storeName} — অর্ডার তালিকা*` : `🛒 *${storeName} — Order List*`);
  if (orderRef) {
    lines.push(isBn ? `অর্ডার আইডি: ${orderRef}` : `Order ID: ${orderRef}`);
  }
  if (fulfillment) {
    lines.push(fulfillment);
  }
  lines.push("");
  items.forEach((it, idx) => {
    const name = String(it?.name || "Item").trim();
    const qtyLabel = String(it?.qtyLabel || it?.quantity || "1").trim();
    const lineAmt = fmtRupees(it?.lineTotal ?? 0, lang);
    const num = isBn ? toBnDigitsLocal(String(idx + 1)) : String(idx + 1);
    lines.push(`${num}. ${name} (${qtyLabel}) — ${lineAmt}`);
  });
  lines.push("");
  lines.push(`${isBn ? "সাবটোটাল" : "Subtotal"}: ${fmtRupees(subtotal, lang)}`);
  if (Number(deliveryFee) > 0) {
    lines.push(`${isBn ? "ডেলিভারি চার্জ" : "Delivery Fee"}: ${fmtRupees(deliveryFee, lang)}`);
  }
  lines.push(`*${isBn ? "মোট" : "Total"}: ${fmtRupees(total, lang)}*`);
  if (Number(savings) > 0.005) {
    lines.push(isBn ? `🎉 সাশ্রয়: ${fmtRupees(savings, lang)}` : `🎉 You save: ${fmtRupees(savings, lang)}`);
  }
  if (shopUrl) {
    lines.push("");
    lines.push(shopUrl);
  }
  return lines.join("\n");
}

export function buildProductWhatsAppText({
  storeName = "KMVS Store",
  productName = "",
  price = 0,
  mrp = 0,
  unitLabel = "",
  lang = "en",
  shopUrl = ""
} = {}) {
  const isBn = lang === "bn";
  const priceStr = fmtRupees(price, lang);
  const mrpNum = Number(mrp) || 0;
  const priceNum = Number(price) || 0;
  const savePart = mrpNum > priceNum + 0.01
    ? (isBn ? ` (MRP ${fmtRupees(mrpNum, lang)})` : ` (MRP ${fmtRupees(mrpNum, lang)})`)
    : "";
  const unitPart = unitLabel ? ` / ${unitLabel}` : "";
  const lines = [
    isBn
      ? `🛍️ *${storeName}*-এ দেখুন:`
      : `🛍️ Check this out at *${storeName}*:`,
    `*${productName}* — ${priceStr}${unitPart}${savePart}`
  ];
  if (shopUrl) lines.push(shopUrl);
  return lines.join("\n");
}

export function validateUpiVpa(rawVpa) {
  const clean = String(rawVpa || "").trim();
  if (!clean) return "";
  if (!VPA_REGEX.test(clean)) return "";
  if (PLACEHOLDER_VPAS.has(clean.toLowerCase())) return "";
  return clean;
}

export function buildSafeUpiUrl({ vpa, payeeName = "Store", amount = 0, note = "Khata Payment" } = {}) {
  const validVpa = validateUpiVpa(vpa);
  if (!validVpa) return "";
  const numAmt = Number(amount);
  if (!Number.isFinite(numAmt) || numAmt <= 0 || numAmt > 500000) return "";
  const cleanName = String(payeeName || "Store").replace(/[\r\n&?=]/g, " ").trim().slice(0, 60) || "Store";
  const cleanNote = String(note || "Khata Payment").replace(/[\r\n&?=]/g, " ").trim().slice(0, 60) || "Khata Payment";
  const params = new URLSearchParams({
    pa: validVpa,
    pn: cleanName,
    am: (Math.round(numAmt * 100) / 100).toFixed(2),
    cu: "INR",
    tn: cleanNote
  });
  return `upi://pay?${params.toString()}`;
}

export function getMonthKeyFromMs(tsMs) {
  const n = Number(tsMs);
  if (!Number.isFinite(n) || n <= 0) return "";
  const d = new Date(n);
  if (Number.isNaN(d.getTime())) return "";
  const y = d.getFullYear();
  const m = String(d.getMonth() + 1).padStart(2, "0");
  return `${y}-${m}`;
}

export function formatMonthChipLabel(monthKey, lang = "en") {
  const match = /^(\d{4})-(\d{2})$/.exec(String(monthKey || ""));
  if (!match) return String(monthKey || "");
  const year = Number(match[1]);
  const monthIdx = Number(match[2]) - 1;
  const d = new Date(year, monthIdx, 1);
  try {
    const locale = lang === "bn" ? "bn-IN" : "en-IN";
    return d.toLocaleDateString(locale, { month: "short", year: "numeric" });
  } catch {
    return monthKey;
  }
}

export function extractAvailableMonths(entries = [], lang = "en", maxMonths = 6) {
  const counts = new Map();
  for (const e of entries) {
    const key = getMonthKeyFromMs(e?.timestampMs);
    if (!key) continue;
    counts.set(key, (counts.get(key) || 0) + 1);
  }
  return Array.from(counts.entries())
    .sort((a, b) => b[0].localeCompare(a[0]))
    .slice(0, maxMonths)
    .map(([key, count]) => ({
      key,
      count,
      label: formatMonthChipLabel(key, lang)
    }));
}

export function filterStandaloneKhataEntries(entries = [], {
  typeFilter = "ALL",
  monthFilter = "ALL",
  searchQuery = "",
  nowMs = Date.now()
} = {}) {
  const now = new Date(nowMs);
  const startOfThisMonth = new Date(now.getFullYear(), now.getMonth(), 1).getTime();
  const startOfLastMonth = new Date(now.getFullYear(), now.getMonth() - 1, 1).getTime();
  const sevenDaysAgo = nowMs - 7 * 24 * 60 * 60 * 1000;
  const q = String(searchQuery || "").trim().toLowerCase();

  return entries.filter((entry) => {
    const isDebit = String(entry?.type || "").toUpperCase() === "DEBIT";
    if (typeFilter === "DEBIT" && !isDebit) return false;
    if (typeFilter === "CREDIT" && isDebit) return false;

    const ts = Number(entry?.timestampMs) || 0;
    if (monthFilter === "THIS_MONTH" && ts < startOfThisMonth) return false;
    if (monthFilter === "LAST_MONTH" && (ts < startOfLastMonth || ts >= startOfThisMonth)) return false;
    if (monthFilter === "LAST_7D" && ts < sevenDaysAgo) return false;
    if (/^\d{4}-\d{2}$/.test(monthFilter) && getMonthKeyFromMs(ts) !== monthFilter) return false;

    if (q) {
      const itemNames = Array.isArray(entry?.items)
        ? entry.items.map((it) => `${it?.name || ""} ${it?.unit || ""}`).join(" ")
        : "";
      const hay = [
        entry?.description,
        entry?.note,
        entry?.billNo,
        entry?.paymentMode,
        entry?.amount != null ? String(entry.amount) : "",
        itemNames
      ]
        .filter(Boolean)
        .join(" ")
        .toLowerCase();
      if (!hay.includes(q)) return false;
    }
    return true;
  });
}

export function computeKhataHealthMetrics({ currentDue = 0, totalCharged = 0, totalPaid = 0 } = {}) {
  const due = Number.isFinite(Number(currentDue)) ? Number(currentDue) : 0;
  const charged = Math.max(0, Number(totalCharged) || 0);
  const paid = Math.max(0, Number(totalPaid) || 0);

  let paidPercent = 100;
  if (charged > 0.005) {
    paidPercent = Math.round(Math.max(0, Math.min(100, (paid / charged) * 100)));
  } else if (due > 0.005) {
    paidPercent = 0;
  }

  let status = "settled";
  if (due > 0.005) status = "due";
  else if (due < -0.005) status = "advance";

  return {
    status,
    paidPercent,
    dueAmount: Math.max(0, Math.round(due * 100) / 100),
    advanceAmount: due < -0.005 ? Math.round(Math.abs(due) * 100) / 100 : 0
  };
}

export function buildSingleBillWhatsAppText({
  storeName = "KMVS Store",
  customerName = "",
  entry = {},
  lang = "en"
} = {}) {
  const isBn = lang === "bn";
  const isDebit = String(entry?.type || "").toUpperCase() === "DEBIT";
  const lines = [];
  lines.push(isBn ? `🧾 *${storeName} — বিল বিবরণ*` : `🧾 *${storeName} — Bill Details*`);
  if (customerName) lines.push(`${isBn ? "গ্রাহক" : "Customer"}: ${customerName}`);
  if (entry?.billNo) lines.push(`${isBn ? "বিল নং" : "Bill"}: #${entry.billNo}`);
  if (entry?.dateText) lines.push(`${isBn ? "তারিখ" : "Date"}: ${entry.dateText}`);
  lines.push(`${isBn ? "ধরন" : "Type"}: ${isDebit ? (isBn ? "বাকি যোগ" : "Due Added") : (isBn ? "পেমেন্ট জমা" : "Payment Received")}`);

  const items = Array.isArray(entry?.items) ? entry.items : [];
  if (items.length > 0) {
    lines.push("");
    items.forEach((it, idx) => {
      const n = isBn ? toBnDigitsLocal(String(idx + 1)) : String(idx + 1);
      const qtyStr = it?.qty != null ? `${it.qty}${it.unit ? " " + it.unit : ""}` : "";
      lines.push(`${n}. ${it?.name || "Item"}${qtyStr ? ` (${qtyStr})` : ""} — ${fmtRupees(it?.lineTotal ?? 0, lang)}`);
    });
  }
  lines.push("");
  lines.push(`*${isBn ? "টাকা" : "Amount"}: ${fmtRupees(entry?.amount ?? 0, lang)}*`);
  if (entry?.balanceAfter != null && Number.isFinite(Number(entry.balanceAfter))) {
    lines.push(`${isBn ? "পরবর্তী ব্যালেন্স" : "Balance after"}: ${fmtRupees(Math.abs(Number(entry.balanceAfter)), lang)}`);
  }
  return lines.join("\n");
}

export function buildStandaloneKhataWhatsAppText({
  storeName = "KMVS Store",
  customerName = "",
  currentDue = 0,
  totalCharged = 0,
  totalPaid = 0,
  entries = [],
  lang = "en",
  khataUrl = ""
} = {}) {
  const isBn = lang === "bn";
  const due = Number(currentDue) || 0;
  const lines = [];
  lines.push(isBn ? `📒 *${storeName} — খাতা সারাংশ*` : `📒 *${storeName} — Khata Summary*`);
  if (customerName) lines.push(`${isBn ? "গ্রাহক" : "Customer"}: ${customerName}`);
  if (due > 0.005) {
    lines.push(`*${isBn ? "মোট বাকি" : "Total Due"}: ${fmtRupees(due, lang)}*`);
  } else if (due < -0.005) {
    lines.push(`*${isBn ? "অগ্রিম জমা" : "Advance Balance"}: ${fmtRupees(Math.abs(due), lang)}*`);
  } else {
    lines.push(`*${isBn ? "কোনো বাকি নেই (₹০.০০)" : "All Settled (₹0.00)"}*`);
  }
  lines.push(`${isBn ? "মোট ক্রয়/বাকি" : "Total Billed"}: ${fmtRupees(totalCharged, lang)}`);
  lines.push(`${isBn ? "মোট পরিশোধ" : "Total Paid"}: ${fmtRupees(totalPaid, lang)}`);

  const recent = Array.isArray(entries) ? entries.slice(0, 5) : [];
  if (recent.length > 0) {
    lines.push("");
    lines.push(isBn ? "সাম্প্রতিক লেনদেন:" : "Recent Transactions:");
    recent.forEach((e) => {
      const isDebit = String(e?.type || "").toUpperCase() === "DEBIT";
      const sign = isDebit ? "+" : "−";
      const desc = String(e?.description || (isDebit ? "Purchase" : "Payment")).slice(0, 38);
      lines.push(`• ${desc}: ${sign}${fmtRupees(e?.amount ?? 0, lang)}`);
    });
  }
  if (khataUrl) {
    lines.push("");
    lines.push(khataUrl);
  }
  return lines.join("\n");
}

export function reconcileLocalClaims(claims = [], ledgerEntries = []) {
  const payments = (Array.isArray(ledgerEntries) ? ledgerEntries : []).filter(
    (e) => String(e?.type || "").toUpperCase() !== "DEBIT"
  );
  return (Array.isArray(claims) ? claims : []).map((claim) => {
    const reportedAt = Number(claim?.reportedAt) || 0;
    const claimAmt = Number(claim?.amount) || 0;
    const matched = payments.some((p) => {
      const ts = Number(p?.timestampMs) || 0;
      const amt = Number(p?.amount) || 0;
      return ts >= reportedAt - 120000 && Math.abs(amt - claimAmt) <= 0.5;
    });
    return {
      ...claim,
      status: matched ? "confirmed" : "pending"
    };
  });
}

const CATEGORY_ICON_RULES = [
  { icon: "🪔", keys: ["agarbatti", "dhoop", "puja", "pooja", "incense", "camphor", "karpoor", "ধূপ", "পূজা"] },
  { icon: "🛍️", keys: ["polythene", "carry", "bag", "back and polythene", "disposable", "paper plate", "cup", "পলিথিন"] },
  { icon: "🌾", keys: ["rice", "chal", "chaal", "atta", "ata", "flour", "maida", "moida", "suji", "sooji", "besan", "muri", "chire", "poha", "grain", "staple", "চাল", "আটা", "ময়দা", "সুজি"] },
  { icon: "🫘", keys: ["dal", "daal", "lentil", "pulse", "masoor", "moong", "chana", "rajma", "ডাল"] },
  { icon: "🫗", keys: ["oil", "tel", "ghee", "mustard", "refined", "cooking oil", "তেল", "ঘি"] },
  { icon: "🌶️", keys: ["spice", "masala", "mosla", "haldi", "holud", "chilli", "chili", "jeera", "jira", "salt", "lobon", "nun", "মসলা", "মশলা", "হলুদ", "লবণ"] },
  { icon: "🍯", keys: ["sugar", "chini", "gur", "jaggery", "honey", "sweet", "candy", "chocolate", "toffee", "চিনি", "গুড়", "মিষ্টি"] },
  { icon: "🍪", keys: ["biscuit", "biskut", "cookie", "snack", "chips", "namkeen", "chanachur", "bhujia", "cake", "bakery", "bread", "rusk", "বিস্কুট", "চানাচুর"] },
  { icon: "🍜", keys: ["noodle", "maggi", "pasta", "chowmein", "vermicelli", "sewai", "instant", "ready", "sauce", "ketchup", "pickle", "achar", "jam", "নুডলস"] },
  { icon: "☕", keys: ["tea", "cha", "chai", "coffee", "kofi", "drink", "beverage", "juice", "soda", "cold", "water", "health drink", "horlicks", "compl", "চা", "কফি"] },
  { icon: "🥛", keys: ["milk", "dudh", "dairy", "paneer", "butter", "curd", "cheese", "egg", "dim", "ice cream", "দুধ", "ডিম"] },
  { icon: "🥬", keys: ["veg", "vegetable", "potato", "alu", "onion", "peaj", "garlic", "ginger", "fruit", "fresh", "সবজি", "আলু", "ফল"] },
  { icon: "🧴", keys: ["soap", "saban", "shampoo", "bath", "body", "face", "skin", "personal", "care", "cream", "lotion", "powder", "cosmetic", "beauty", "hair", "deo", "perfume", "সাবান", "শ্যাম্পু"] },
  { icon: "🧼", keys: ["detergent", "surf", "wash", "clean", "dish", "floor", "harpic", "phenyl", "household", "home", "broom", "mop", "ডিটারজেন্ট", "পরিষ্কার"] },
  { icon: "🪥", keys: ["tooth", "paste", "brush", "oral", "dental", "mouth", "টুথপেস্ট"] },
  { icon: "🍼", keys: ["baby", "diaper", "infant", "kids", "child", "শিশু"] },
  { icon: "✏️", keys: ["stationery", "pen", "pencil", "copy", "book", "notebook", "school", "office", "খাতা", "কলম"] },
  { icon: "🥜", keys: ["dry fruit", "nut", "badam", "kismis", "kaju", "almond", "khejur", "dates", "বাদাম", "কিশমিশ"] },
  { icon: "💡", keys: ["battery", "bulb", "electric", "hardware", "match", "lighter", "mosquito", "coil", "repellent"] }
];

export function getCategoryIcon(categoryName) {
  const clean = String(categoryName || "").trim().toLowerCase();
  if (!clean || clean === "all" || clean === "সব") return "🛒";
  for (const rule of CATEGORY_ICON_RULES) {
    if (rule.keys.some((k) => clean.includes(k))) {
      return rule.icon;
    }
  }
  return "🧺";
}

export function getInstantSearchSuggestions(products = [], rawQuery = "", lang = "en", limit = 5) {
  const q = String(rawQuery || "").trim().toLowerCase();
  if (!q || !Array.isArray(products) || products.length === 0) return [];
  const maxItems = Math.max(1, Math.min(10, Number(limit) || 5));
  const scored = [];

  for (const p of products) {
    if (!p || !matchesProductSearch(p, q)) continue;
    const nameEn = String(p.nameEn || "").trim();
    const nameBn = String(p.nameBn || "").trim();
    const primaryName = lang === "bn" ? (nameBn || nameEn) : (nameEn || nameBn);
    const altName = lang === "bn" ? (nameEn && nameEn !== primaryName ? nameEn : "") : (nameBn && nameBn !== primaryName ? nameBn : "");
    const primaryLower = primaryName.toLowerCase();
    const enLower = nameEn.toLowerCase();
    const bnLower = nameBn.toLowerCase();
    const catLower = String(p.category || "").toLowerCase();

    let score = 0;
    if (primaryLower === q || enLower === q || bnLower === q) score += 100;
    else if (primaryLower.startsWith(q) || enLower.startsWith(q) || bnLower.startsWith(q)) score += 60;
    else if (primaryLower.includes(` ${q}`) || enLower.includes(` ${q}`)) score += 35;
    else if (primaryLower.includes(q) || enLower.includes(q) || bnLower.includes(q)) score += 20;
    else if (catLower.includes(q)) score += 10;
    else score += 5; // alias match

    const inStock = p.inStock !== false && (p.stockQty == null || Number(p.stockQty) > 0);
    if (inStock) score += 12;
    const price = Number(p.price ?? p.sellingPrice ?? 0) || 0;
    const mrp = Number(p.mrp ?? 0) || 0;
    if (mrp > price + 0.01) score += 4;

    scored.push({
      score,
      item: {
        id: String(p.id || ""),
        name: primaryName || "Item",
        altName,
        category: String(p.category || "").trim(),
        price,
        mrp,
        unit: String(p.unit || "").trim(),
        inStock
      }
    });
  }

  scored.sort((a, b) => {
    if (b.score !== a.score) return b.score - a.score;
    return a.item.name.localeCompare(b.item.name);
  });

  return scored.slice(0, maxItems).map((s) => s.item);
}

export function computeKhataMonthlySummary(entries = [], nowMs = Date.now()) {
  const now = new Date(Number.isFinite(Number(nowMs)) ? Number(nowMs) : Date.now());
  const startOfThisMonth = new Date(now.getFullYear(), now.getMonth(), 1).getTime();
  let thisMonthAdded = 0;
  let thisMonthPaid = 0;
  let debitCount = 0;
  let creditCount = 0;

  for (const entry of Array.isArray(entries) ? entries : []) {
    const ts = Number(entry?.timestampMs) || 0;
    if (ts < startOfThisMonth) continue;
    const amt = Math.max(0, Number(entry?.amount) || 0);
    if (String(entry?.type || "").toUpperCase() === "DEBIT") {
      thisMonthAdded += amt;
      debitCount += 1;
    } else {
      thisMonthPaid += amt;
      creditCount += 1;
    }
  }

  const r2 = (v) => Math.round(v * 100) / 100;
  return {
    thisMonthAdded: r2(thisMonthAdded),
    thisMonthPaid: r2(thisMonthPaid),
    netChange: r2(thisMonthAdded - thisMonthPaid),
    debitCount,
    creditCount,
    entryCount: debitCount + creditCount
  };
}

export function computeDueReminderInfo({
  currentDue = 0,
  entries = [],
  nowMs = Date.now(),
  minDays = 7
} = {}) {
  const due = Number(currentDue) || 0;
  const now = Number.isFinite(Number(nowMs)) ? Number(nowMs) : Date.now();
  const threshold = Math.max(1, Number(minDays) || 7);
  if (due <= 0.005) {
    return { shouldRemind: false, daysPending: 0 };
  }

  const validEntries = (Array.isArray(entries) ? entries : [])
    .filter((e) => Number(e?.timestampMs) > 0)
    .slice()
    .sort((a, b) => Number(a.timestampMs) - Number(b.timestampMs));

  if (validEntries.length === 0) {
    return { shouldRemind: false, daysPending: 0 };
  }

  let streakStartMs = 0;
  let lastPaymentMs = 0;
  let earliestDebitMs = 0;

  for (const e of validEntries) {
    const ts = Number(e.timestampMs);
    const isDebit = String(e?.type || "").toUpperCase() === "DEBIT";
    if (isDebit && earliestDebitMs === 0) earliestDebitMs = ts;
    if (!isDebit && ts > lastPaymentMs) lastPaymentMs = ts;

    if (e.balanceAfter != null && Number.isFinite(Number(e.balanceAfter))) {
      if (Number(e.balanceAfter) <= 0.005) {
        streakStartMs = 0;
      } else if (isDebit && streakStartMs === 0) {
        streakStartMs = ts;
      }
    } else if (isDebit && streakStartMs === 0) {
      streakStartMs = ts;
    }
  }

  let anchorMs = 0;
  if (streakStartMs > 0 && lastPaymentMs > streakStartMs) {
    anchorMs = lastPaymentMs;
  } else if (streakStartMs > 0) {
    anchorMs = streakStartMs;
  } else if (lastPaymentMs > 0) {
    anchorMs = lastPaymentMs;
  } else {
    anchorMs = earliestDebitMs;
  }

  if (!anchorMs || anchorMs > now) {
    return { shouldRemind: false, daysPending: 0 };
  }

  const daysPending = Math.floor((now - anchorMs) / (24 * 60 * 60 * 1000));
  return {
    shouldRemind: daysPending >= threshold,
    daysPending: Math.max(0, daysPending)
  };
}

export function parseTimestampMsValue(raw) {
  if (typeof raw === "number" && Number.isFinite(raw)) return raw;
  if (raw && typeof raw.toMillis === "function") return raw.toMillis();
  if (raw && typeof raw.seconds === "number") return raw.seconds * 1000;
  const n = Number(raw);
  return Number.isFinite(n) && n > 0 ? n : 0;
}

export function isShareLinkRevokedOrExpired(linkData, nowMs = Date.now()) {
  if (!linkData || typeof linkData !== "object") return true;
  const revoked =
    linkData.revoked === true ||
    linkData.active === false ||
    String(linkData.status || "").toLowerCase() === "revoked";
  const expiresAt = parseTimestampMsValue(linkData.expiresAt);
  const customerId = String(linkData.customerId || "").trim();
  return revoked || (expiresAt > 0 && expiresAt < nowMs) || !customerId;
}

function normalizeMirrorItemList(rawItems) {
  if (!Array.isArray(rawItems)) return [];
  return rawItems.slice(0, 60).map((it) => {
    if (!it || typeof it !== "object") return null;
    const n = String(it.n || "").trim();
    const nb = String(it.nb || "").trim();
    const q = String(it.q || "").trim();
    const r = Number(it.r);
    const a = Number(it.a);
    if (!n && !nb) return null;
    return {
      n: n || nb,
      nb,
      q,
      r: Number.isFinite(r) ? r : 0,
      a: Number.isFinite(a) ? a : 0
    };
  }).filter(Boolean);
}

function optionalFiniteNum(val) {
  if (val === null || val === undefined || val === "") return null;
  const n = Number(val);
  return Number.isFinite(n) ? n : null;
}

export function normalizePublicLedgerDocs(rawDocs = [], fallbackCustomerId = "") {
  if (!Array.isArray(rawDocs)) return [];
  const entries = [];
  for (const docItem of rawDocs) {
    if (!docItem) continue;
    const docId = String(docItem.id || "").trim();
    const data = typeof docItem.data === "function" ? (docItem.data() || {}) : (docItem.data || docItem);
    if (!data || typeof data !== "object") continue;
    if (data.isDeleted === true) continue;
    const entryId = String(data.id || docId).trim();
    if (!entryId) continue;
    entries.push({
      id: entryId,
      partyType: String(data.partyType || "CUSTOMER"),
      partyId: String(data.partyId || fallbackCustomerId),
      partyName: String(data.partyName || ""),
      type: String(data.type || "DEBIT"),
      amount: Number(data.amount) || 0,
      datetime: parseTimestampMsValue(data.datetime),
      note: String(data.note || "").trim(),
      referenceId: String(data.referenceId || "").trim(),
      dueDate: String(data.dueDate || "").trim(),
      items: normalizeMirrorItemList(data.items),
      subtotal: optionalFiniteNum(data.subtotal),
      discount: optionalFiniteNum(data.discount),
      total: optionalFiniteNum(data.total),
      paidNow: optionalFiniteNum(data.paidNow),
      dueAdded: optionalFiniteNum(data.dueAdded),
      paymentMode: String(data.paymentMode || "").trim(),
      billNo: String(data.billNo || "").trim()
    });
  }
  return entries;
}


