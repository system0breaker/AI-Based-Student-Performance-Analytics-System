# AI-Based Student Performance Analytics System

A web app that helps teachers find students who are at risk of failing **early in the semester**, and shows **why** each student was flagged.

Faculty upload attendance and marks as CSV files and click **Run predictions**. Each student gets a **Low / Medium / High** risk level and the main reasons behind it (for example, low attendance). Students can log in to see their own report and try a what-if simulator.

![Dashboard](docs/screenshots/dashboard.png)

## Features

- Risk prediction with a machine-learning model (Logistic Regression)
- Clear reasons for every prediction
- What-if simulator: "what if my attendance goes up to 90%?"
- CSV upload for students, marks and attendance
- Dashboards with charts and a "needs attention" list
- Separate logins for Admin, Faculty and Student
- Keeps working with simple rules even if the ML service is down

## Tech Stack

| Part | Technology |
|---|---|
| Frontend | HTML, CSS, JavaScript, Chart.js |
| Backend | Java 17, Spring Boot, Spring Security |
| Database | MySQL 8 |
| Machine learning | Python, Flask, scikit-learn |

## How to Run

You need **Java 17**, **Maven**, **Python 3.11** and **MySQL 8**.

**1. Start the ML service**

```bash
cd ml-service
pip install -r requirements.txt
python app.py
```

**2. Start the backend** (in a new terminal)

```powershell
$env:DB_PASS = "your_mysql_password"
cd backend
mvn spring-boot:run
```

The database and demo data are created automatically.

**3. Open** http://localhost:8080/login.html

| Role | Email | Password |
|---|---|---|
| Faculty | prof.sharma@college.edu | faculty123 |
| Student | rahul.kumar@college.edu | student123 |
| Admin | admin@college.edu | admin123 |

## Results

The model was trained on 800 synthetic student records and tested on 160 of them.

| Model | Recall | Accuracy |
|---|---|---|
| **Logistic Regression** (used) | **0.92** | 0.91 |
| Decision Tree | 0.78 | 0.88 |

It caught 46 of the 50 at-risk students in the test set. Because it was trained on synthetic data, it should be retrained on real college data before real use.

## Screenshots

| Student report | What-if simulator |
|---|---|
| ![Student report](docs/screenshots/student-report.png) | ![What-if](docs/screenshots/what-if.png) |

## Team

- Prabhat Kumar (2301330120065)
- Prakhar Singh (2301330120067)
- Prashant Pandey (2301330120070)

**Supervisor:** Mr. Anshul Varshney, Assistant Professor, NIET Greater Noida
