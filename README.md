# AI-Based Student Performance Analytics System

A web application that helps college faculty spot students who are at risk of failing **early in the semester**, while there is still time to help them, and shows **why** each student was flagged.

Faculty upload attendance and marks as CSV files and click one button. Every student gets a risk probability, a Low / Medium / High risk level and the top factors behind it (for example *low attendance* or *2 pending backlogs*). Students can log in to see their own report and try a what-if simulator ("what if my attendance goes up to 90%?").

> Capstone Project - B.Tech Computer Science, Noida Institute of Engineering and Technology (NIET), Greater Noida.

![Faculty dashboard](docs/screenshots/dashboard.png)

---

## Features

- **Risk prediction** - a Logistic Regression model (scikit-learn) scores every student of a semester in one batch call.
- **Explanations** - the top factors for each student come straight from the model: `coefficient x scaled feature value`.
- **What-if simulator** - change attendance, internal marks, study hours or assignments and see the new risk instantly. Nothing is saved.
- **Fallback rules** - if the ML service is down, the backend scores students with simple rules instead of failing. Each prediction records whether it came from the `MODEL` or the `FALLBACK`.
- **Prediction history** - predictions are never overwritten, so a student's risk can be tracked over time.
- **CSV upload** - students, marks and attendance files are checked row by row. Bad rows are reported with the row number and reason. Uploading the same file again updates records instead of duplicating them.
- **Dashboards** - risk distribution, subject-wise internal marks, attendance vs marks, and a "needs attention" list (Chart.js).
- **Role-based access** - Admin, Faculty and Student roles with Spring Security. Passwords are stored as BCrypt hashes, and a student can only ever open their own record.

## Screenshots

| Login | Student report |
|---|---|
| ![Login](docs/screenshots/login.png) | ![Student report](docs/screenshots/student-report.png) |

| CSV upload | What-if simulator |
|---|---|
| ![Upload](docs/screenshots/upload.png) | ![What-if](docs/screenshots/what-if.png) |

---

## How it works

```
 Browser (HTML, CSS, JavaScript, Chart.js)
        |
        |  REST / JSON, session cookie
        v
 Spring Boot backend  (port 8080)
   Spring Security -> Controllers -> Services -> JPA repositories ----> MySQL 8 (sps_db)
                                        |
                                        |  POST /predict  (9 features per student, 5 s timeout)
                                        v
                          Flask ML service  (port 5000)
                          StandardScaler + Logistic Regression
                          returns probability, risk level, top factors
```

1. Faculty upload students, marks and attendance CSV files.
2. Faculty click **Run predictions**.
3. The backend builds 9 features for each student:
   `attendance_percent`, `internal1_avg`, `internal2_avg`, `internal3_avg`, `assignment_avg`, `lab_avg`, `prev_cgpa`, `backlogs`, `study_hours_per_week`.
4. The ML service returns a probability for each student, and the backend turns it into a risk level:

   | Risk level | Probability |
   |---|---|
   | Low | below 0.35 |
   | Medium | 0.35 to 0.65 |
   | High | 0.65 and above |

5. If the ML service can't be reached, the fallback rules are used instead:
   - **High:** attendance below 75%, internal average below 40%, or 2+ backlogs.
   - **Medium:** attendance below 85%, internal average below 55%, or 1 backlog.
6. Results are saved and shown on the dashboard and student reports.

The feature order is shared between Java (`FeatureBuilderService.FEATURE_ORDER`) and Python (`ml-service/features.py`). The backend checks it against `models/feature_names.json` at startup and refuses to start if they differ.

---

## Tech stack

| Layer | Technology |
|---|---|
| Frontend | HTML, CSS, JavaScript, Chart.js 4.4 |
| Backend | Java 17, Spring Boot 3.2.5 (Web, Security, Data JPA, Validation), OpenCSV 5.9, Maven |
| Database | MySQL 8 |
| ML service | Python 3.11, Flask 3.0, scikit-learn 1.4, pandas, NumPy, joblib |
| Tests | JUnit 5, Mockito |

## Project structure

```
student-performance-analytics/
├── backend/                     Spring Boot application
│   └── src/main/
│       ├── java/com/analytics/sps/
│       │   ├── config/          security, startup feature check
│       │   ├── controller/      REST endpoints
│       │   ├── service/         prediction, fallback rules, CSV import, analytics
│       │   ├── entity/ dto/ repository/ exception/
│       └── resources/
│           ├── static/          HTML pages, CSS, JS, sample CSV files
│           ├── application.properties
│           └── data.sql         demo users, subjects, students, marks, attendance
├── ml-service/                  Python ML service
│   ├── app.py                   Flask API (/health, /predict)
│   ├── features.py              feature list (shared contract with Java)
│   ├── generate_synthetic_data.py
│   ├── prepare_data.py
│   ├── train_model.py
│   ├── models/                  model.pkl, scaler.pkl, feature_names.json
│   └── reports/                 metrics.txt, confusion_matrix.png
├── sample-data/                 example CSV files for upload
└── docs/screenshots/
```

---

## Running it locally

### Requirements

- JDK 17 or later
- Maven 3.8 or later
- Python 3.11
- MySQL 8 running on `localhost:3306`

### 1. Database

The backend creates the `sps_db` database by itself if it doesn't exist. You only need to tell it your MySQL username and password. They are read from environment variables, so they never go into the code. If not set, they default to `root` / `root`.

```powershell
# Windows PowerShell
$env:DB_USER = "root"
$env:DB_PASS = "your_mysql_password"
```

```cmd
:: Windows Command Prompt
set DB_USER=root
set DB_PASS=your_mysql_password
```

```bash
# Linux / macOS
export DB_USER=root
export DB_PASS=your_mysql_password
```

Set these in the same terminal you will start the backend from.

### 2. ML service

```bash
cd ml-service
python -m venv .venv
.venv\Scripts\activate          # Linux/macOS: source .venv/bin/activate
pip install -r requirements.txt
python app.py
```

The trained model is already in `ml-service/models/`, so training is optional. To retrain from scratch:

```bash
python prepare_data.py   # builds data/processed/students_features.csv
python train_model.py    # trains the models, writes models/ and reports/
```

Check that the service is up: open http://localhost:5000/health. It should return `{"model_loaded": true, "status": "UP"}`.

### 3. Backend and frontend

In a second terminal (with `DB_USER` / `DB_PASS` set):

```bash
cd backend
mvn spring-boot:run
```

On startup, Hibernate creates the tables and `data.sql` loads the demo data.

### 4. Open the app

Go to http://localhost:8080/login.html and log in with one of the demo accounts below. Then, on the dashboard, click **Run predictions**.

> The charts load Chart.js from a CDN, so the browser needs an internet connection for them to appear.

### Demo accounts

These accounts exist only in the demo seed data (`data.sql`).

| Role | Email | Password |
|---|---|---|
| Admin | `admin@college.edu` | `admin123` |
| Faculty | `prof.sharma@college.edu` | `faculty123` |
| Faculty | `prof.gupta@college.edu` | `faculty123` |
| Student | `rahul.kumar@college.edu` | `student123` |
| Student | `priya.singh@college.edu` | `student123` |
| Student | `amit.patel@college.edu` | `student123` |

Admin currently has the same access as Faculty.

### Running the tests

```bash
cd backend
mvn test
```

There are 8 unit tests covering the fallback rules, feature building and CSV import.

---

## API

All endpoints are under `/api` and need a logged-in session.

| Method | Endpoint | Who can use it | What it does |
|---|---|---|---|
| POST | `/api/auth/me` | Any logged-in user | Current user's name, email and role |
| GET | `/api/students` | Any logged-in user | Student list with `semester`, `branch`, `riskLevel`, `page`, `size` filters. Students get only their own row. |
| GET | `/api/students/{id}` | Faculty, Admin, or that student | Profile, marks, attendance and latest prediction |
| GET | `/api/students/{id}/prediction-history` | Faculty, Admin, or that student | All past predictions |
| POST | `/api/students/{id}/what-if` | Faculty, Admin, or that student | Score changed values without saving, e.g. `{"changes": {"attendance_percent": 90}}` |
| POST | `/api/upload/students` | Faculty, Admin | Upload students CSV (max 5 MB) |
| POST | `/api/upload/marks` | Faculty, Admin | Upload marks CSV |
| POST | `/api/upload/attendance` | Faculty, Admin | Upload attendance CSV |
| POST | `/api/predictions/run` | Faculty, Admin | Score a semester, e.g. `{"semester": 5}` |
| GET | `/api/analytics/dashboard` | Faculty, Admin | Dashboard numbers and chart data |
| GET | `/api/analytics/ml-health` | Faculty, Admin | Whether the ML service is up |

Upload the CSV files in this order: **students, then marks, then attendance**. Marks and attendance refer to students by roll number. Example files are in `sample-data/`.

---

## Model results

The model was trained on **800 synthetic student records** made by `generate_synthetic_data.py` (seed 42). 251 of them (31.4%) are at risk. The data was split 640 for training and 160 for testing, stratified. The numbers below are from `ml-service/reports/metrics.txt`.

| Metric (at-risk class) | Logistic Regression (used) | Decision Tree, depth 5 (baseline) |
|---|---|---|
| **Recall** | **0.92** | 0.78 |
| Precision | 0.81 | 0.81 |
| F1-score | 0.86 | 0.80 |
| Accuracy | 0.91 | 0.88 |
| At-risk students missed (out of 50) | **4** | 11 |

**Why recall is the main metric:** a missed at-risk student gets no help, while a false alarm only costs a mentor a short conversation. That's why the model is trained with `class_weight="balanced"` and judged mainly on recall.

**Why Logistic Regression:** its coefficients can be read directly, so each prediction can be explained factor by factor. Attendance has the strongest effect, followed by study hours and previous CGPA, while backlogs push the risk up.

`prepare_data.py` can also use the real UCI Student Performance dataset: put `student-por.csv` in `ml-service/data/raw/`. The model in this repository was trained on the synthetic data.

---

## Limitations

- The model is trained on synthetic data. It must be retrained and checked on real college data before anyone relies on it.
- Predictions are meant to support teachers, not replace their judgement.
- Data comes in through CSV upload only; there's no link to a college ERP or LMS yet.
- There's no admin screen for managing users; demo users come from `data.sql`.

## Future work

- Retrain on real multi-semester data and check fairness across branches.
- E-mail / SMS alerts when a student becomes high risk.
- A log of mentoring sessions to see which interventions actually help.
- ERP / LMS integration, Docker deployment and HTTPS.

---

## Team

| Name | Roll No. |
|---|---|
| Prabhat Kumar | 2301330120065 |
| Prakhar Singh | 2301330120067 |
| Prashant Pandey | 2301330120070 |

**Supervisor:** Mr. Anshul Varshney, Assistant Professor, Department of Computer Science, NIET Greater Noida
