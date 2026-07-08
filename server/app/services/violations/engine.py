import os
import json
from typing import Dict, Any, List
from app.core.logger import logger
from app.core.config import settings
from app.services.violations.evaluators import (
    ViolationEvaluator,
    NoHelmetEvaluator,
    TripleRidingEvaluator,
)

class ViolationEngine:
    def __init__(self):
        self.rules_path = settings.VIOLATION_RULES_PATH
        self.rules = self._load_rules()
        self.evaluators: Dict[str, ViolationEvaluator] = {}
        
        # Register default active evaluators (Speeding is NOT registered by default)
        self.register_evaluator(NoHelmetEvaluator())
        self.register_evaluator(TripleRidingEvaluator())

    def _load_rules(self) -> Dict[str, Any]:
        """
        Loads the rule config file or falls back to standard values.
        """
        default_rules = {
            "no_helmet": {"enabled": True, "confidence_threshold": 0.80, "trigger_on_missing_helmet": False},
            "triple_riding": {"enabled": True, "confidence_threshold": 0.70, "min_riders": 3},
        }
        if not os.path.exists(self.rules_path):
            logger.warning(f"Rules config file not found at {self.rules_path}. Using internal defaults.")
            return default_rules
        try:
            with open(self.rules_path, 'r') as f:
                config = json.load(f)
                rules = config.get("rules", default_rules)
                logger.info(f"Loaded violation rules from {self.rules_path}")
                return rules
        except Exception as e:
            logger.error(f"Failed to load rules JSON from {self.rules_path}: {e}. Falling back to default.")
            return default_rules

    def reload_rules(self):
        """
        Triggers rule reload (hot reload support).
        """
        self.rules = self._load_rules()

    def register_evaluator(self, evaluator: ViolationEvaluator):
        """
        Add/register a new violation evaluator dynamically.
        """
        self.evaluators[evaluator.rule_key] = evaluator
        logger.info(f"Registered violation evaluator: {evaluator.name} under key '{evaluator.rule_key}'")

    def unregister_evaluator(self, rule_key: str):
        """
        Remove/unregister a violation evaluator dynamically.
        """
        if rule_key in self.evaluators:
            evaluator = self.evaluators.pop(rule_key)
            logger.info(f"Unregistered violation evaluator: {evaluator.name}")

    def evaluate_frame_violations(
        self, 
        detections: List[Dict[str, Any]], 
        speed_telemetry: float = 0.0,
        **kwargs
    ) -> List[Dict[str, Any]]:
        """
        Analyzes a frame's detections and returns triggered violations.
        Uses registered evaluators to perform checks.
        """
        violations = []
        
        # Build standard telemetry dictionary
        telemetry = {
            **kwargs
        }

        for rule_key, evaluator in self.evaluators.items():
            rule_config = self.rules.get(rule_key, {})
            if rule_config.get("enabled", False):
                try:
                    eval_violations = evaluator.evaluate(detections, telemetry, rule_config)
                    violations.extend(eval_violations)
                except Exception as e:
                    logger.error(f"Error running evaluator {evaluator.name}: {e}")

        return violations

# Global violation engine singleton
violation_engine = ViolationEngine()
