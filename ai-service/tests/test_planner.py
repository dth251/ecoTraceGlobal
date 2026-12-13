import itertools
import json
import random
from pathlib import Path

import pytest
from ortools.sat.python import cp_model

from app.schemas import PlannerRequest
from app.services import planner


FIXTURES = Path(__file__).parent / "fixtures" / "d3"
BASE_CASE = json.loads((FIXTURES / "solve-request.json").read_text(encoding="utf-8"))
BUDGETS = json.loads((FIXTURES / "budgets.json").read_text(encoding="utf-8"))
POOLS = {"BIOMASS_BOILER": "DIESEL", "LED_LIGHTING": "GRID", "SOLAR_ROOFTOP": "GRID", "VFD_MOTOR": "GRID"}


def assert_exhaustive(request: PlannerRequest):
    options = sorted(request.options, key=lambda row: row.code)
    best = None
    for lots in itertools.product(*(range(option.limit + 1) for option in options)):
        cost = sum(n * row.cost_milli_vnd for n, row in zip(lots, options))
        if request.budget_milli_vnd is not None and cost > request.budget_milli_vnd:
            continue
        reductions = {
            pool: sum(n * row.reduction_micro_kg for n, row in zip(lots, options) if row.pool == pool)
            for pool in ("GRID", "DIESEL")
        }
        if request.caps_micro_kg is not None and any(
            reductions[pool] > cap for pool, cap in request.caps_micro_kg.items()
        ):
            continue
        reduction = sum(reductions.values())
        if request.target_micro_kg is not None and reduction < request.target_micro_kg:
            continue
        key = (cost, -reduction, lots) if request.mode == "MIN_COST" else (-reduction, cost, lots)
        if best is None or key < best:
            best = key

    result = planner.solve(request)
    if best is None:
        assert result.model_dump() == {"status": "INFEASIBLE", "selection": []}
    else:
        assert result.status == "OPTIMAL"
        assert [(item.code, item.lots) for item in result.selection] == [
            (row.code, n) for row, n in zip(options, best[2]) if n > 0
        ]
    return result


@pytest.mark.parametrize("case", BUDGETS, ids=[str(case["budgetVnd"]) for case in BUDGETS])
def test_budget_examples_match_the_independent_search(case):
    request = PlannerRequest.model_validate({**BASE_CASE, "budget_milli_vnd": case["budgetVnd"] * 1000})
    result = assert_exhaustive(request)
    actual = {row.code: row.lots for row in result.selection}
    led, motors, solar = [actual.get(code, 0) for code in ("LED_LIGHTING", "VFD_MOTOR", "SOLAR_ROOFTOP")]
    assert [led, motors, solar] == [case["led"], case["motors"], case["solarKwp"]]
    kwh = 108 * led + 8_000 * motors + 1_300 * solar
    assert {
        "investmentVnd": led * 300_000 + motors * 17_000_000 + solar * 9_500_000,
        "reductionMicroKg": kwh * 618_700,
        "savingVnd": kwh * 1833,
    } == {field: case[field] for field in ("investmentVnd", "reductionMicroKg", "savingVnd")}


@pytest.mark.parametrize(("target", "budget", "expected"), [
    (24_748_000_000, None, {"LED_LIGHTING": 100, "SOLAR_ROOFTOP": 4, "VFD_MOTOR": 3}),
    (24_748_000_000, 100_000_000_000, None),
    (29_573_860_000, None, {"LED_LIGHTING": 100, "SOLAR_ROOFTOP": 10, "VFD_MOTOR": 3}),
    (29_573_860_001, None, None),
    (29_697_600_000, None, None),
])
def test_minimum_cost_examples(target, budget, expected):
    request = PlannerRequest.model_validate({
        **BASE_CASE, "mode": "MIN_COST", "target_micro_kg": target, "budget_milli_vnd": budget,
    })
    result = assert_exhaustive(request)
    if expected is None:
        assert result.status == "INFEASIBLE"
    else:
        assert {row.code: row.lots for row in result.selection} == expected


def test_minimum_cost_with_a_different_baseline():
    request = PlannerRequest.model_validate({
        **BASE_CASE,
        "mode": "MIN_COST",
        "target_micro_kg": 24_000_000_000,
        "budget_milli_vnd": None,
        "caps_micro_kg": {"GRID": 200_000_000_000, "DIESEL": 0},
    })
    result = assert_exhaustive(request)
    assert {row.code: row.lots for row in result.selection} == {"LED_LIGHTING": 89, "SOLAR_ROOFTOP": 4, "VFD_MOTOR": 3}


def make_option(code, cost=0, reduction=10, limit=1):
    return {
        "code": code, "pool": POOLS[code], "limit": limit,
        "cost_milli_vnd": cost, "reduction_micro_kg": reduction,
    }


def small_cases():
    randomizer = random.Random(42)
    for _ in range(100):
        options = [
            make_option(code, randomizer.randint(0, 100), randomizer.randint(1, 100), randomizer.randint(1, 4))
            for code in randomizer.sample(list(POOLS), randomizer.randint(1, 4))
        ]
        yield {
            "options": options,
            "budget_milli_vnd": randomizer.randint(0, 400),
            "caps_micro_kg": {"GRID": randomizer.randint(0, 800), "DIESEL": randomizer.randint(0, 800)},
        }, randomizer.randint(1, 800)


@pytest.mark.parametrize(("body", "target"), list(small_cases()))
def test_small_cases_exhaustively_in_both_modes(body, target):
    assert_exhaustive(PlannerRequest.model_validate({**body, "mode": "MAX_REDUCTION"}))
    assert_exhaustive(PlannerRequest.model_validate({**body, "mode": "MIN_COST", "target_micro_kg": target}))


@pytest.mark.parametrize("reverse", [False, True])
def test_ties_break_in_code_order_with_zero_cost_and_a_shared_grid_cap(reverse):
    options = [make_option(code) for code in POOLS]
    request = PlannerRequest.model_validate({
        "mode": "MAX_REDUCTION",
        "budget_milli_vnd": 0,
        "caps_micro_kg": {"GRID": 10, "DIESEL": 0},
        "options": options[::-1] if reverse else options,
    })
    result = assert_exhaustive(request)
    assert result.model_dump() == {"status": "OPTIMAL", "selection": [{"code": "VFD_MOTOR", "lots": 1}]}


def test_only_one_feasible_combination():
    request = PlannerRequest.model_validate({
        "mode": "MIN_COST", "target_micro_kg": 10, "caps_micro_kg": {"GRID": 10, "DIESEL": 0},
        "options": [make_option("LED_LIGHTING")],
    })
    assert assert_exhaustive(request).selection[0].lots == 1


def test_exact_integer_objectives_above_float_precision():
    request = PlannerRequest.model_validate({
        "mode": "MAX_REDUCTION", "budget_milli_vnd": 1,
        "options": [
            make_option("LED_LIGHTING", cost=1, reduction=2**53 + 1),
            make_option("SOLAR_ROOFTOP", cost=1, reduction=2**53),
        ],
    })
    assert assert_exhaustive(request).selection[0].code == "LED_LIGHTING"


class ScriptedSolver:
    def __init__(self, statuses):
        self.statuses = iter(statuses)
        self.parameters = cp_model.CpSolver().parameters

    def solve(self, model):
        return next(self.statuses)

    def value(self, expression):
        return 1


@pytest.mark.parametrize("statuses", [
    [cp_model.FEASIBLE],
    [cp_model.OPTIMAL, cp_model.UNKNOWN],
    [cp_model.OPTIMAL, cp_model.OPTIMAL, cp_model.UNKNOWN],
])
def test_preserves_feasible_incumbent_when_optimization_is_incomplete(monkeypatch, statuses):
    solver = ScriptedSolver(statuses)
    monkeypatch.setattr(cp_model, "CpSolver", lambda: solver)
    request = PlannerRequest.model_validate({
        "mode": "MAX_REDUCTION", "budget_milli_vnd": 0, "options": [make_option("LED_LIGHTING")],
    })
    assert planner.solve(request).model_dump() == {
        "status": "FEASIBLE", "selection": [{"code": "LED_LIGHTING", "lots": 1}],
    }
    assert solver.parameters.num_search_workers == 1
    assert solver.parameters.random_seed == 42
    assert 0 < solver.parameters.max_time_in_seconds <= 1.5


@pytest.mark.parametrize(("statuses", "exception"), [
    ([cp_model.UNKNOWN], planner.PlannerTimeout),
    ([cp_model.MODEL_INVALID], planner.PlannerModelError),
    ([cp_model.INFEASIBLE], planner.PlannerModelError),
    ([cp_model.OPTIMAL, cp_model.INFEASIBLE], planner.PlannerModelError),
])
def test_solver_failures_are_not_empty_feasible_plans(monkeypatch, statuses, exception):
    solver = ScriptedSolver(statuses)
    monkeypatch.setattr(cp_model, "CpSolver", lambda: solver)
    with pytest.raises(exception):
        planner.solve(PlannerRequest.model_validate(BASE_CASE))


@pytest.mark.parametrize("initial_optimum", [False, True])
def test_uses_one_wall_clock_deadline(monkeypatch, initial_optimum):
    timestamps = iter([100, 100.4, 101.6] if initial_optimum else [100, 101.6])
    solver = ScriptedSolver([cp_model.OPTIMAL] if initial_optimum else [])
    monkeypatch.setattr(planner, "monotonic", lambda: next(timestamps))
    monkeypatch.setattr(cp_model, "CpSolver", lambda: solver)
    request = PlannerRequest.model_validate(BASE_CASE)
    if initial_optimum:
        assert planner.solve(request).status == "FEASIBLE"
        assert solver.parameters.max_time_in_seconds == pytest.approx(1.1)
    else:
        with pytest.raises(planner.PlannerTimeout):
            planner.solve(request)
