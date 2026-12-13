"""Compare shipment evidence from candidates that the backend has already filtered."""

import re
import unicodedata

from app.schemas import (
    CargoGroup,
    MatchEvidence,
    ShipmentComparison,
    ShipmentComparisons,
    ShipmentMatchRequest,
    ShipmentMatchResponse,
)

_LEGAL_PREFIXES = (("cong", "ty", "tnhh"), ("cong", "ty", "cp"), ("cong", "ty"), ("tnhh",), ("cp",))
_STEEL_GROUPS = {CargoGroup.STEEL, CargoGroup.STEEL_EAF}


def _name_tokens(name: str | None) -> tuple[str, ...]:
    text = unicodedata.normalize("NFD", (name or "").casefold().replace("đ", "d"))
    text = "".join(ch if ch.isalnum() else " " for ch in text if not unicodedata.category(ch).startswith("M"))
    normalized = " ".join(text.split())
    normalized = re.sub(r"\bcty\b", "cong ty", normalized)
    normalized = re.sub(r"\btrach nhiem huu han\b", "tnhh", normalized)
    normalized = re.sub(r"\bco phan\b", "cp", normalized)
    return tuple(normalized.split())


def _name_without_legal_prefix(tokens: tuple[str, ...]) -> tuple[str, ...]:
    for prefix in _LEGAL_PREFIXES:
        if tokens[:len(prefix)] == prefix:
            return tokens[len(prefix):]
    return tokens


def compare_parties(shipper: str | None, seller: str | None) -> MatchEvidence:
    shipper_tokens, seller_tokens = _name_tokens(shipper), _name_tokens(seller)
    if not shipper_tokens or not seller_tokens:
        return MatchEvidence.UNKNOWN
    if shipper_tokens == seller_tokens:
        return MatchEvidence.MATCH

    shipper_name = _name_without_legal_prefix(shipper_tokens)
    seller_name = _name_without_legal_prefix(seller_tokens)
    if not all(any(character.isalpha() for word in name for character in word)
               for name in (shipper_name, seller_name)):
        return MatchEvidence.UNKNOWN
    if set(shipper_name).intersection(seller_name):
        return MatchEvidence.UNKNOWN
    return MatchEvidence.DIFFERENT


def compare_cargo(cargo_group: CargoGroup | None, material_group: CargoGroup | None) -> MatchEvidence:
    if cargo_group is None or material_group is None:
        return MatchEvidence.UNKNOWN
    if cargo_group == material_group:
        return MatchEvidence.MATCH
    if {cargo_group, material_group} == _STEEL_GROUPS:
        return MatchEvidence.UNKNOWN
    return MatchEvidence.DIFFERENT


def compare_shipments(request: ShipmentMatchRequest) -> ShipmentMatchResponse:
    return ShipmentMatchResponse(
        shipments=[
            ShipmentComparisons(
                shipment_id=shipment.shipment_id,
                comparisons=[
                    ShipmentComparison(
                        material_id=candidate.material_id,
                        party=compare_parties(shipment.shipper_name, candidate.seller_name),
                        cargo=compare_cargo(shipment.cargo_group, candidate.material_group),
                    )
                    for candidate in shipment.candidates
                ],
            )
            for shipment in request.shipments
        ]
    )
