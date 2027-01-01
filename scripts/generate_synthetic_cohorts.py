import json
import os
import random
from datetime import datetime, timedelta

random.seed(42)

def generate_cohort():
    start_date = datetime(2026, 12, 1, 8, 0)
    days = []

    # Day index 28 (Day 29) is the last meal: its HRV/RHR prodrome lands on Day 30, the demo "today".
    nightshade_days = {3, 10, 17, 24, 28}
    sleep_confounder_days = {8, 20}
    dairy_safe_days = {2, 6, 13, 19, 27}
    gluten_safe_days = {1, 7, 14, 21}

    for day_idx in range(30):
        current_date = start_date + timedelta(days=day_idx)
        date_str = current_date.strftime("%Y-%m-%d")

        meals = [
            {
                "timestamp": (current_date + timedelta(hours=1)).isoformat(),
                "name": "Oatmeal with blueberries and walnuts",
                "calories": 380,
                "protein_g": 12,
                "carbs_g": 52,
                "fat_g": 14,
                "fiber_g": 8,
                "trigger_flags": []
            },
            {
                "timestamp": (current_date + timedelta(hours=5)).isoformat(),
                "name": "Grilled chicken breast with white rice and steamed broccoli",
                "calories": 520,
                "protein_g": 45,
                "carbs_g": 55,
                "fat_g": 11,
                "fiber_g": 4,
                "trigger_flags": []
            }
        ]

        if day_idx in nightshade_days:
            meals.append({
                "timestamp": (current_date + timedelta(hours=11)).isoformat(),
                "name": "Roasted tomato and bell pepper gluten-free pasta with olive oil",
                "calories": 610,
                "protein_g": 18,
                "carbs_g": 92,
                "fat_g": 20,
                "fiber_g": 7,
                "trigger_flags": ["NIGHTSHADES"]
            })
        elif day_idx in dairy_safe_days:
            meals.append({
                "timestamp": (current_date + timedelta(hours=11)).isoformat(),
                "name": "Plain Greek yogurt bowl with sliced banana",
                "calories": 290,
                "protein_g": 22,
                "carbs_g": 38,
                "fat_g": 5,
                "fiber_g": 3,
                "trigger_flags": ["DAIRY"]
            })
        elif day_idx in gluten_safe_days:
            meals.append({
                "timestamp": (current_date + timedelta(hours=11)).isoformat(),
                "name": "Turkey sandwich on sourdough with lettuce",
                "calories": 540,
                "protein_g": 32,
                "carbs_g": 58,
                "fat_g": 18,
                "fiber_g": 4,
                "trigger_flags": ["GLUTEN"]
            })
        else:
            meals.append({
                "timestamp": (current_date + timedelta(hours=11)).isoformat(),
                "name": "Baked salmon with quinoa and asparagus",
                "calories": 580,
                "protein_g": 42,
                "carbs_g": 45,
                "fat_g": 25,
                "fiber_g": 6,
                "trigger_flags": []
            })

        is_nightshade_prodrome = (day_idx - 1) in nightshade_days
        is_nightshade_flare = (day_idx - 2) in nightshade_days
        is_sleep_flare = day_idx in sleep_confounder_days

        if is_sleep_flare:
            sleep_hours = round(random.uniform(3.9, 4.6), 1)
            hrv_ms = random.randint(29, 35)
            resting_hr = random.randint(72, 77)
            joint_pain = random.randint(6, 8)
            fatigue = random.randint(7, 9)
            gut_score = random.randint(2, 4)
            rapid3 = round(random.uniform(14.5, 18.0), 1)
            promis_fatigue_t = round(random.uniform(64.0, 69.0), 1)
            crp_mg_l = round(random.uniform(3.2, 4.8), 1)
            notes = "Severe sleep disruption (<4.5 hrs); confounder flare."
        elif is_nightshade_flare:
            sleep_hours = round(random.uniform(6.8, 7.6), 1)
            hrv_ms = random.randint(31, 38)
            resting_hr = random.randint(71, 76)
            joint_pain = random.randint(7, 9)
            fatigue = random.randint(7, 9)
            gut_score = random.randint(5, 7)
            rapid3 = round(random.uniform(16.0, 21.0), 1)
            promis_fatigue_t = round(random.uniform(66.0, 72.0), 1)
            crp_mg_l = round(random.uniform(8.5, 12.4), 1)
            notes = "48-hour post-nightshade inflammatory flare."
        elif is_nightshade_prodrome:
            sleep_hours = round(random.uniform(6.5, 7.3), 1)
            hrv_ms = random.randint(38, 43)
            resting_hr = random.randint(68, 72)
            joint_pain = random.randint(3, 4)
            fatigue = random.randint(4, 5)
            gut_score = random.randint(2, 3)
            rapid3 = round(random.uniform(7.5, 10.0), 1)
            promis_fatigue_t = round(random.uniform(55.0, 59.0), 1)
            crp_mg_l = round(random.uniform(4.5, 6.2), 1)
            notes = "24-hour autonomic prodrome (HRV dip + RHR rise)."
        else:
            sleep_hours = round(random.uniform(7.1, 8.2), 1)
            hrv_ms = random.randint(54, 64)
            resting_hr = random.randint(59, 64)
            joint_pain = random.randint(1, 3)
            fatigue = random.randint(1, 3)
            gut_score = random.randint(0, 2)
            rapid3 = round(random.uniform(2.5, 5.5), 1)
            promis_fatigue_t = round(random.uniform(46.0, 51.0), 1)
            crp_mg_l = round(random.uniform(1.2, 2.6), 1)
            notes = "Baseline low-symptom day."

        days.append({
            "day": day_idx + 1,
            "date": date_str,
            "biometrics": {
                "hrv_rmssd_ms": hrv_ms,
                "resting_hr_bpm": resting_hr,
                "sleep_hours": sleep_hours
            },
            "clinical_scores": {
                "joint_pain_0_10": joint_pain,
                "fatigue_0_10": fatigue,
                "gut_symptoms_0_10": gut_score,
                "rapid3_0_30": rapid3,
                "promis29_fatigue_t_score": promis_fatigue_t,
                "is_flare_day": rapid3 >= 12.0 or joint_pain >= 6
            },
            "biomarkers": {
                "crp_mg_l": crp_mg_l,
                "esr_mm_hr": int(crp_mg_l * 2.4 + 4)
            },
            "meals": meals,
            "notes": notes
        })

    output = {
        "patient_profile": {
            "cohort_id": "NIH-NOURISH-DEMO-001",
            "primary_condition": "Rheumatoid Arthritis & Secondary Sjogren's",
            "baseline_hrv_ms": 58,
            "baseline_rhr_bpm": 61,
            "planted_ground_truth": {
                "true_trigger": "NIGHTSHADES",
                "lag_window_hours": "24-72",
                "confounder_days": [9, 21],
                "safe_tested_foods": ["DAIRY", "GLUTEN"]
            }
        },
        "timeline": days
    }

    # One file, two apps: Android reads it from assets, iOS from its bundled resources.
    for out_dir in ("android/app/src/main/assets", "ios/calorietracker/Resources/SyntheticCohort"):
        os.makedirs(out_dir, exist_ok=True)
        out_path = f"{out_dir}/synthetic_patient_cohort.json"
        with open(out_path, "w", encoding="utf-8") as f:
            json.dump(output, f, indent=2)
        print(f"Generated {out_path} with {len(days)} days of longitudinal data.")

if __name__ == "__main__":
    generate_cohort()
