"""Solve one bounded investment plan using exact integer coefficients."""

from time import monotonic

from ortools.sat.python import cp_model

from app.schemas import PlannerRequest, PlannerResponse, PlannerSelection


SOLVE_TIME_SECONDS = 1.5


class PlannerTimeout(RuntimeError):
    """The time budget expired before the solver found a feasible plan."""


class PlannerModelError(RuntimeError):
    """The solver rejected the model or returned an inconsistent status."""


def solve(request: PlannerRequest) -> PlannerResponse:
    deadline = monotonic() + SOLVE_TIME_SECONDS
    options = sorted(request.options, key=lambda option: option.code)
    model = cp_model.CpModel()
    lots = [model.new_int_var(0, option.limit, option.code) for option in options]
    cost = cp_model.LinearExpr.weighted_sum(lots, [option.cost_milli_vnd for option in options])
    reductions = [option.reduction_micro_kg for option in options]
    reduction = cp_model.LinearExpr.weighted_sum(lots, reductions)

    if request.budget_milli_vnd is not None:
        model.add(cost <= request.budget_milli_vnd)
    if request.caps_micro_kg is not None:
        for pool, cap in request.caps_micro_kg.items():
            pool_reductions = [
                coefficient if option.pool == pool else 0
                for option, coefficient in zip(options, reductions)
            ]
            model.add(cp_model.LinearExpr.weighted_sum(lots, pool_reductions) <= cap)
    if request.mode == "MIN_COST":
        model.add(reduction >= request.target_micro_kg)
        objectives = [(model.minimize, cost), (model.maximize, reduction)]
    else:
        objectives = [(model.maximize, reduction), (model.minimize, cost)]
    objectives.extend((model.minimize, variable) for variable in lots)

    solver = cp_model.CpSolver()
    solver.parameters.num_search_workers = 1
    solver.parameters.random_seed = 42
    incumbent: list[PlannerSelection] | None = None

    for set_objective, objective in objectives:
        set_objective(objective)
        remaining = deadline - monotonic()
        if remaining <= 0:
            break
        solver.parameters.max_time_in_seconds = remaining
        status = solver.solve(model)

        if status == cp_model.UNKNOWN:
            break
        if status == cp_model.INFEASIBLE and incumbent is None and request.mode == "MIN_COST":
            return PlannerResponse(status="INFEASIBLE", selection=[])
        if status not in (cp_model.OPTIMAL, cp_model.FEASIBLE):
            raise PlannerModelError(f"Unexpected CP-SAT status: {status}")

        chosen = [solver.value(variable) for variable in lots]
        incumbent = [
            PlannerSelection(code=option.code, lots=count)
            for option, count in zip(options, chosen)
            if count > 0
        ]
        if status == cp_model.FEASIBLE:
            break
        # Read the expression as an integer. objective_value uses floating point.
        model.add(objective == solver.value(objective))
    else:
        return PlannerResponse(status="OPTIMAL", selection=incumbent)

    if incumbent is None:
        raise PlannerTimeout()
    return PlannerResponse(status="FEASIBLE", selection=incumbent)
