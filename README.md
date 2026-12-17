# Member Directory

A private, phone-friendly directory. **Only people in the directory can sign in.**
Members browse the A–Z list, search by name, and open profiles (photo, age, phone, email) with Call / Text buttons.
Administrators can also add and delete people, import the spreadsheet, upload photos, and reset passwords.

---

## 1. Try it on your computer

Requires Java 25+ (Maven is included as `./mvnw`).

```bash
ADMIN_EMAIL=you@example.com ADMIN_PASSWORD=pick-a-temp-password ./mvnw spring-boot:run
```

In IntelliJ, use the **Run Directory** run configuration instead. Add `ADMIN_EMAIL` and `ADMIN_PASSWORD` under
*Edit Configurations → Runner → Environment variables* the first time.

Open <http://localhost:8080>, sign in with that email and password, and choose your own password.
Local data lives in `data/db/` (ignored by git).

## 2. Add everyone (from the website)

1. **Prepare the spreadsheet.** The first row must have these column names (order doesn't matter; see `data/members.example.csv`):

   | Column    | Required | Notes                                                         |
   |-----------|----------|---------------------------------------------------------------|
   | firstName | yes      |                                                               |
   | lastName  | yes      |                                                               |
   | birthDate | no       | `1990-05-31` or `5/31/1990`. The age is calculated from this. |
   | phone     | no       |                                                               |
   | email     | yes      | must be unique                                                |
   | username  | no       | empty means the email is the username                         |
   | role      | no       | `ADMIN` for administrators, empty for everyone else           |

2. **Save it as CSV.** Excel: *File → Save As → CSV UTF-8*. Google Sheets: *File → Download → CSV*.
3. In the app, open the menu (your initials, top right) → **Import spreadsheet**, then choose the file.
4. Click **Download passwords (CSV)**. You can only download it **once**. Send each person *only their own*
   username and temporary password, privately. They choose their own password at first sign-in.
5. Menu → **Upload photos**. Name each photo after the person's email (`ada@example.com.jpg`).
   You can select many at once (about 30 per upload works well). To change a single photo, use the person's profile.

Importing again is safe. New people are added. People already in the directory keep their password, and their
name, birthdate and phone are refreshed from the sheet, so a re-import is also how you fix typos.

## 3. Everyday use (administrator)

- **Add a person:** **+ Add** at the top. Their temporary password is shown once.
- **Change a photo / reset a forgotten password / delete:** open their profile → *Administrator* section.
  A deleted person loses access immediately.

## 4. Put it online

The repository includes a `Dockerfile`, so any host that builds from a Dockerfile works.
Render, Railway and Fly.io all do, and each also provides PostgreSQL. With Render, for example:

1. Push this folder to a **private** GitHub repository. Your `data/` folder is excluded automatically.
2. Render → *New PostgreSQL* (copy its **Internal Database URL**).
3. Render → *New Web Service* → your repository → it detects the Dockerfile.
4. Add these environment variables:

   | Variable          | Value                                                                     |
   |-------------------|---------------------------------------------------------------------------|
   | `DATABASE_URL`    | the database URL from step 2 (`postgres://…` is fine)                     |
   | `REMEMBER_ME_KEY` | a long random secret: run `openssl rand -base64 32` and paste the output  |
   | `ADMIN_EMAIL`     | your email                                                                |
   | `ADMIN_PASSWORD`  | a temporary password (10+ characters). You'll change it after signing in. |

5. Open the site's `https://…` address, sign in, and follow section 2.

`ADMIN_EMAIL` only does something when the directory has **no** administrator. If that email is already in the
directory, that person is made an administrator. Otherwise, a new account is created.

## 5. Put it on your phone's home screen

Open the site in Safari (iPhone) or Chrome (Android) → Share / menu → **Add to Home Screen**.
It opens full-screen like an app and stays signed in for 30 days.

## Security built in

- Every page and photo requires sign-in, and search engines are told not to index the site.
- Passwords are stored as Bcrypt hashes. Temporary passwords must be replaced at first sign-in.
- After 5 wrong passwords, sign-in for that account pauses for 15 minutes.
- Only administrators can reach `/admin/...`. An import can promote someone to admin but never demotes anyone.

## Command-line import (optional)

Instead of the website, you can import from files on the computer running the app:

```bash
./mvnw spring-boot:run -Dspring-boot.run.arguments="--app.import.csv=data/members.csv"
```

Photos are read from `data/photos/` (named by email), and temporary passwords are written to
`data/initial-passwords.csv`. Delete that file once everyone has their password.

## Tests

```bash
./mvnw test
```
