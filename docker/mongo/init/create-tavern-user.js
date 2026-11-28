// Run by the mongo image once, when the `mongo-data` volume is first initialized (after the root user is created).
// Creates the least-privileged user tavern connects as: readWrite on its own database only.
const fs = require('fs');

const database = process.env.TAVERN_MONGO_DATABASE;
const username = process.env.TAVERN_MONGO_USERNAME;
const password = fs.readFileSync(process.env.TAVERN_MONGO_PASSWORD_FILE, 'utf8').trim();

db.getSiblingDB(database).createUser({
    user: username,
    pwd: password,
    roles: [{ role: 'readWrite', db: database }]
});
print(`Created MongoDB user '${username}' with readWrite on '${database}'`);
