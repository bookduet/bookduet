CREATE TABLE "bookduet_own"."library_books" (
	"book_id" integer PRIMARY KEY NOT NULL,
	"at" timestamp with time zone DEFAULT now() NOT NULL
);
--> statement-breakpoint
CREATE TABLE "bookduet_own"."switches" (
	"name" text PRIMARY KEY NOT NULL,
	"on" boolean NOT NULL
);
--> statement-breakpoint
ALTER TABLE "bookduet_own"."choices" ADD COLUMN "lists" boolean;