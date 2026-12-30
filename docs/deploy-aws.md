# Deploy to AWS

The whole application runs on one EC2 server with Docker Compose. Everything is done from **AWS CloudShell**, a terminal inside the AWS website that is already signed in. No access key or SSH key is stored on your own computer.

```
Browser ── HTTPS 443 ──> Caddy (certificate) ──> nginx (pages, /api) ──> Spring Boot ──> PostgreSQL
                                                                                   ├──> Redis
                                                                                   └──> RabbitMQ
```

Only Caddy is open to the internet, on ports 80 and 443. The SSH port opens for one address while a deployment runs, and closes again.

## What it costs

On the AWS **Free plan** nothing is charged. Usage is taken from credits: $100 at sign-up and up to $100 more for small tasks. The plan ends after 6 months or when the credits are used up, whichever comes first. The site then goes offline, and AWS deletes the data 90 days later.

Mumbai list prices, December 2026, without tax:

| | Per month, always on | Per month, switched off |
| --- | --- | --- |
| Server, `t3.small` (2 GB) | $16.35 | $0 |
| Fixed address | $3.65 | $3.65 |
| Disk, 20 GB | $1.82 | $1.82 |
| **Total** | **about $22** | **about $5.50** |

So $100 lasts about 4.5 months always on. With $140 or more, the 6-month limit comes first.

**To stay on the Free plan:** never press *Upgrade*, and do not join AWS Organizations, set up Control Tower or join the AWS Partner Network, because AWS then moves the account to the Paid plan by itself. `deploy/aws.sh create` reads the plan first and creates nothing on a Paid plan.

Sources: [plans](https://docs.aws.amazon.com/awsaccountbilling/latest/aboutv2/free-tier-plans.html), [free EC2 types](https://docs.aws.amazon.com/AWSEC2/latest/UserGuide/ec2-free-tier-usage.html), [address price](https://aws.amazon.com/vpc/pricing/), AWS price list for `ap-south-1`.

## First deployment

1. Sign in to the [AWS Console](https://console.aws.amazon.com/) and choose the region **Asia Pacific (Mumbai)** at the top right.
2. Open **CloudShell** (the `>_` icon in the top bar). Choose **Actions**, **Upload file**, and upload the `.bundle` file with the source code.
3. Get the code and check the plan. The answer must say `FREE`.

   ```sh
   git clone *.bundle queueless && cd queueless
   deploy/aws.sh check
   ```

4. Create the server. It prints the server's address.

   ```sh
   deploy/aws.sh create
   ```

5. Get a free host name: sign in at [duckdns.org](https://www.duckdns.org), add a name, put the server's address in **current ip** and press **update ip**.
6. Build and start. The first time takes several minutes; keep the tab open. If the connection breaks, run the same command again.

   ```sh
   deploy/aws.sh deploy YOUR-NAME.duckdns.org
   deploy/aws.sh logins
   ```

`logins` shows the random passwords made on the server. Give interviewers only `SAMPLE_DATA_PASSWORD`; the accounts are in the [README](../README.md). The admin password stays with you.

This is a demonstration, so the invented sample hospital is switched on. Do not enter data of real patients. Its live queues are filled only on the day it is created, and between 9 am and 8 pm.

## Later

| | |
| --- | --- |
| Credits left, server state | `deploy/aws.sh status` |
| New version | upload the new bundle, then in `queueless`: `git pull ../NEW.bundle main` and `deploy/aws.sh deploy ...` |
| Switch off and on | `deploy/aws.sh stop`, `deploy/aws.sh start` |
| Delete everything | `deploy/aws.sh delete` |

Each deployment first saves the database to `/opt/queueless/backups` on the server and keeps the last five. They are on the same disk, so they help after a bad release, not after a lost server. `/opt/queueless/.env` holds the only copy of the secrets.

## Why it is built this way

- **One server, not ECS and RDS.** Managed services would use up the credits several times faster. The price is that a restart means a short outage. The next step for a real hospital would be RDS for PostgreSQL, ElastiCache, Amazon MQ and several application containers behind a load balancer.
- **2 GB is enough.** With all containers limited to 1.45 GB and 2 CPUs on a test machine, 50 requests per second for 30 seconds had no failures, and 95% took less than 61 ms. This was not measured on AWS. `QUEUELESS_INSTANCE_TYPE=c7i-flex.large` before `create` gives 4 GB for about $62 a month instead of $16.
- **No surprise use of credits.** The server runs in *standard* CPU mode: after long heavy load it gets slower, where the default mode would cost more.
- **Images are built on the server.** No registry is needed. The site stays up while a new version is built, and is briefly away while containers are replaced.
