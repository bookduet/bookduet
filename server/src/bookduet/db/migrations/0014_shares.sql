CREATE TABLE "bookduet_own"."shares" (
	"user_id" integer PRIMARY KEY NOT NULL,
	"id" text NOT NULL,
	"removed" integer[] DEFAULT '{}'::int[] NOT NULL,
	"home" jsonb
);
--> statement-breakpoint
ALTER TABLE "bookduet_own"."histories" ADD COLUMN "from_phone" boolean DEFAULT false NOT NULL;