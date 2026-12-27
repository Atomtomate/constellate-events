# The events service on the server

The service and its own Postgres run in Docker (`compose.yaml`), reachable only on the server
itself, at `127.0.0.1:3002`. The server's nginx passes one thing on from outside: the calendar
address, `https://events.<domain>/events/calendar/<token>.ics` (`events.conf`). Every night at 05:25
`update.sh` backs up the database into `/var/backups/constellate-events` and brings the service to
the newest `main`: what is merged today is live tomorrow morning.

`deploy/update.log` says what happened. A good night ends in "Nothing changed" or "Updated to …".
After an ERROR the version before runs on, unless the new one failed only after taking over or its
database did not start; the next night tries again either way. An ERROR can also mean a night without
a backup: see whether its dump is there. For a merged change at once, run
`/opt/constellate-events/deploy/update.sh`; if the connection drops, run it again.

## Setting it up

Logged in as the user who runs Docker on the server, in this order. Nothing else on the server is
touched, but for one thing: each night clears build cache that no build used for a week, for every
project, since Docker does not do it by itself.

**1. Room for it.** The first line has to print nothing: otherwise port 3002 is taken, so stop and
ask. The second shows the memory: the first build needs about 1 GB of what it calls "available" for
a minute or two, and so does every night on which `main` changed. With less, stop and ask: the image
can then be built on GitHub instead (GHCR), and the server only fetches it.

```bash
ss -ltn | grep ':3002 '
free -m
```

**2. The first start.** A few minutes; it ends in "Updated to …". If the connection drops, run only
the last line again; if that file is not there yet, the whole block.

```bash
sudo install -d -o "$USER" -g "$USER" /opt/constellate-events /var/backups/constellate-events &&
git clone https://github.com/Atomtomate/constellate-events.git /opt/constellate-events &&
/opt/constellate-events/deploy/update.sh
```

`curl -s 127.0.0.1:3002/events/health` then prints `{"status":"ok"}`. The first run made
`deploy/db.env` and `deploy/service.env`, which hold the database's password and the calendar's
token. They never leave this server, and no session sees them.

**3. Every night.**

```bash
sudo tee /etc/cron.d/constellate-events > /dev/null <<END
PATH=/usr/sbin:/usr/bin:/sbin:/bin
25 5 * * * $USER cd /opt/constellate-events && deploy/update.sh >> deploy/update.log 2>&1
END
```

**4. The PC.** The program on the PC talks to `127.0.0.1:3002` on the PC. This carries that to the
server while the window stays open, with the user and server you log in with:

```bash
ssh -N -L 3002:127.0.0.1:3002 USER@SERVER
```

**5. The address**, once the name leads to this server. Put the name into the first line, and into
the second the server's certbot with its full path (`command -v certbot` finds it if it is on the
path): the renewal below runs from cron, which knows no other path.

```bash
NAME=events.example.net
CERTBOT=/full/path/to/certbot
cd /opt/constellate-events/deploy
sed "s/events.example.net/$NAME/g" events-http.conf | sudo tee /etc/nginx/conf.d/events-http.conf > /dev/null
sudo nginx -t && sudo systemctl reload nginx || sudo rm /etc/nginx/conf.d/events-http.conf
sudo "$CERTBOT" certonly --nginx -d "$NAME" --deploy-hook "systemctl reload nginx"
```

Once that says the certificate was saved:

```bash
sed "s/events.example.net/$NAME/g" events.conf | sudo tee /etc/nginx/conf.d/events.conf > /dev/null
sudo nginx -t && sudo systemctl reload nginx || sudo rm /etc/nginx/conf.d/events.conf
echo "43 4,16 * * * root $CERTBOT renew -q --cert-name $NAME" | sudo tee -a /etc/cron.d/constellate-events
sudo "$CERTBOT" renew --dry-run --cert-name "$NAME"
curl -s -o /dev/null -w '%{http_code}\n' "https://$NAME/events/health"
```

The renewal's trial has to end in success, and the last line has to print `404`: from outside,
nothing but the calendar answers. The cron line renews this certificate when it is due, and does
nothing when the server's certbot has already done it.

**6. The calendar address.** This prints it on your screen. Give it to your calendars, and to
nobody else: whoever has it can read every event.

```bash
echo "https://$NAME/events/calendar/$(sed -n 's/^CONSTELLATE_EVENTS_FEED_TOKEN=//p' service.env).ics"
```

**7. A copy off this server**, before the first real events. The dumps lie on the disk they are
meant to survive: until a copy elsewhere is set up for all projects, keep one by hand, or switch on a
backup of the whole server.

## A new calendar address

When the address has got out. The old one answers 404 at once; every calendar needs the new one.

```bash
cd /opt/constellate-events/deploy &&
sed -i "s/^CONSTELLATE_EVENTS_FEED_TOKEN=.*/CONSTELLATE_EVENTS_FEED_TOKEN=$(openssl rand -hex 32)/" service.env &&
docker compose up -d --wait service
```

`up` and not `restart`: only a new container reads `service.env` again. Then step 6.

## A version that runs but is wrong

Revert its pull request and run `update.sh`. If it brought a migration, correct it forward instead:
the version before may not know the newer database.

## Restoring

Any dump will do, one from an older version too. This replaces the whole database, so run
`update.sh` first if what is in it now should be kept as a dump as well.

**1. On the server**, stop the service and put the dump in:

```bash
cd /opt/constellate-events/deploy &&
docker compose stop service &&
docker compose exec -T db pg_restore -U events -d postgres --clean --if-exists --create < /var/backups/constellate-events/FILE.dump
```

**2. On the PC**, before the service starts again: close the events program, and rename
`%LOCALAPPDATA%\Constellate\events\events.sqlite`, for example to `events-before-restore.sqlite`.
Do not delete it: it may be the only place that still has what was entered after the backup. The
program fetches everything anew when it opens. It sets its copy aside by itself when it notices a
restore, but not once the restored database has counted past the copy, which can happen as soon as
the service runs again.

**3. On the server**, start it. It brings an older database up to date as it starts.

```bash
docker compose start service
```

If step 1 stops halfway, the service is off: run it again at once, with the right file name. The
nightly run would start the service again, on a database that may be half restored.
