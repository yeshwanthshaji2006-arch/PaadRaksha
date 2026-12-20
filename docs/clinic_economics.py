"""Illustrative first-year clinic costs in INR. Run python clinic_economics.py --help."""
import argparse
from math import ceil


def sites_required(volume, months, price, variable, fixed, review, setup):
    contribution = volume * months * (price - variable) - setup
    return ceil((fixed + review) / contribution) if contribution > 0 else None


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    for key, value in dict(volume=100, months=12, price=20, variable=4, fixed=120000,
                           review=0, setup=6000, hourly=300).items():
        parser.add_argument("--" + key, type=int, default=value, help=f"default {value}")
    a = parser.parse_args()
    if min(vars(a).values()) < 0 or not 1 <= a.months <= 12 or not a.hourly:
        parser.error("Use nonnegative amounts, 1–12 active months and a positive hourly cost")
    margin = a.volume * (a.price - a.variable)
    print("Monthly clinic fee", a.volume * a.price)
    print("Minutes saved per record needed to offset fee", round(a.price * 60 / a.hourly, 2))
    print("Monthly contribution per site", margin)
    print("Setup payback in active months", round(a.setup / margin, 2) if margin > 0 else "unreachable")
    for cohort, cost in [("new", a.setup), ("retained", 0)]:
        n = sites_required(a.volume, a.months, a.price, a.variable, a.fixed, a.review, cost)
        print("Break-even sites if all", cohort, n if n is not None else "unreachable")
