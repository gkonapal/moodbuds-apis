# MoodBuds VPS deployment

This deployment keeps TLS and static frontend delivery on the host Nginx instance. Docker runs MySQL and the Java 21 API only. The API is published to `127.0.0.1:8080`, never directly to the internet.

## Server layout

```text
/srv/moodbuds/app       Compose file, production environment and backend image context
/srv/moodbuds/media     Persistent product images and mood banners
/srv/moodbuds/logs      Spring Boot rolling logs
/srv/moodbuds/backups   Database and media backups
/var/www/moodbuds       Live frontend (currently the coming-soon page)
/var/www/moodbuds-staging  Full-application staging frontend
```

## Build artifacts on the development machine

1. Run the backend test suite and package the JAR.
2. Copy the packaged JAR to `deploy/backend/moodbuds-api.jar`.
3. Build the frontend with `VITE_API_BASE_URL=/api/v1` and `VITE_USE_MOCK_API=false`.
4. Export the current `mb` database to `deploy/artifacts/moodbuds.sql`.
5. Package the *contents* of `storage/media` (not the parent `media` directory),
   the deployment directory and the frontend `dist` directory. After extraction,
   a local file such as `storage/media/moods/happy.jpg` must be located at
   `/srv/moodbuds/media/moods/happy.jpg`; an extra
   `/srv/moodbuds/media/media/` level will break uploaded product images and mood banners.

The current frontend working tree contains uncommitted application work. Build that exact working tree; do not deploy the older remote branch.

## First server deployment

Create the server directories:

```bash
sudo install -d -m 750 -o moodbudsdeploy -g moodbudsdeploy /srv/moodbuds/{app,media,logs,backups}
sudo install -d -m 755 -o moodbudsdeploy -g www-data /var/www/moodbuds-staging
```

Copy `compose.production.yml`, `backend/`, `.env.production`, database dump and media into the matching paths. Protect secrets:

```bash
chmod 600 /srv/moodbuds/app/.env.production
sudo chown -R 10001:10001 /srv/moodbuds/media /srv/moodbuds/logs
```

Build and start MySQL first:

```bash
cd /srv/moodbuds/app
docker compose --env-file .env.production -f compose.production.yml up -d mysql
docker compose --env-file .env.production -f compose.production.yml ps
```

Import the database only into an empty database:

```bash
docker compose --env-file .env.production -f compose.production.yml exec -T mysql \
  sh -c 'exec mysql -uroot -p"$MYSQL_ROOT_PASSWORD" "$MYSQL_DATABASE"' \
  < /srv/moodbuds/backups/moodbuds.sql
```

Then build and start the backend:

```bash
docker compose --env-file .env.production -f compose.production.yml up -d --build backend
docker compose --env-file .env.production -f compose.production.yml ps
curl --fail http://127.0.0.1:8080/actuator/health
```

## Staging Nginx

Create a staging DNS `A` record pointing to the VPS and install the supplied
Nginx configuration. MoodBuds provides its own customer/admin authentication,
so the staging virtual host does not add a second HTTP Basic Auth prompt.
Verify HTTP before requesting a certificate:

```bash
sudo cp /srv/moodbuds/app/nginx/staging.moodbuds.in.conf /etc/nginx/sites-available/staging.moodbuds.in
sudo ln -s /etc/nginx/sites-available/staging.moodbuds.in /etc/nginx/sites-enabled/staging.moodbuds.in
sudo nginx -t
sudo systemctl reload nginx
sudo certbot --nginx -d staging.moodbuds.in
```

## Required verification before cutover

- Public catalogue, mood filters, search and product media
- Customer registration, login and session refresh
- Wishlist and cart transfers, totals and coupons
- Checkout address and pincode serviceability
- Razorpay test payment, webhook, order redirect and refund
- Shiprocket order creation, booking, webhook and reconciliation
- Admin categories, subcategories, product create/edit and image upload
- Order status, returns, quality checks and refunds
- Database and media backup/restore rehearsal

Do not replace `/var/www/moodbuds` until staging passes this checklist.
