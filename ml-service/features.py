# The order of this list is the contract with the Java backend
# (FeatureBuilderService.FEATURE_ORDER). If you reorder it, retrain the
# model and change the Java side too - the backend refuses to start if the
# two disagree.
FEATURE_NAMES = [
    "attendance_percent",
    "internal1_avg",
    "internal2_avg",
    "internal3_avg",
    "assignment_avg",
    "lab_avg",
    "prev_cgpa",
    "backlogs",
    "study_hours_per_week",
]
