# Clinic economics in rupees

Every number here is a planning assumption. The clinic pays once per completed documented encounter. Retries and incomplete records are free. These are gross operating scenarios before taxes, founder salaries, research, insurance, device purchases and regulatory costs. They cannot establish profitability.

| Input | Illustrative base | How to replace it |
|---|---:|---|
| Price per completion | ₹20 | Signed pilot terms |
| Support and delivery per completion | ₹4 | Support minutes and variable costs across all attempts divided by completions |
| Annual fixed operating budget | ₹120,000 | ₹60k maintenance, ₹36k support overhead, ₹24k administration |
| New site | ₹6,000 | ₹3k acquisition, ₹2k training, ₹1k setup |
| Completions per site per month | 100 | Eligible visits × consent × completion rate |

Each base completion contributes ₹16. A mature site contributes ₹19,200 annually. Covering fixed operating costs requires 7,500 annual completions or seven mature full-year sites. If every site is new, ten sites are needed (₹120,000 / ₹13,200 rounded up). Direct acquisition and setup payback takes 3.75 months at 100 completions per month, excluding fixed costs. At 50 per month it takes 7.5 months.

**Buyer example.** At ₹180 per staff hour, 100 attempts of eight minutes each, ₹3 cleaning per attempt and 80 completions, cost per completion is ₹20 + (₹24 + ₹3) / 0.8 = ₹53.75 before equipment and clinician time. At 60 completions it rises to ₹65. Compare with the same costs under usual care. No savings are assumed.

| Scenario | Fee × monthly volume | Sites Y1 / Y2 / Y3 | Annual revenue Y1 / Y2 / Y3 | Operating balance Y1 / Y2 / Y3 |
|---|---|---|---|---|
| Conservative | 10 × 50 | 1 / 2 / 3 | 6,000 / 12,000 / 18,000 | −122,400 / −118,800 / −115,200 |
| Base | 20 × 100 | 2 / 5 / 10 | 48,000 / 120,000 / 240,000 | −93,600 / −42,000 / 42,000 |
| Optimistic | 30 × 150 | 3 / 9 / 18 | 162,000 / 486,000 / 972,000 | 2,400 / 265,200 / 668,400 |

The base case still has a cumulative ₹93,600 deficit after year three. Assumes no churn, full-year sites and no delayed collections. Recalculate with [Python](evidence/overnight_economics.py). Costs and achievable volumes require interviews and time studies.
