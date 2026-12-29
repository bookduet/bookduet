CREATE TABLE "bookduet_own"."drop_library" (
	"id" integer PRIMARY KEY NOT NULL,
	"library_id" integer NOT NULL
);
--> statement-breakpoint
CREATE TABLE "bookduet_own"."drop_moves" (
	"dock_file_id" integer PRIMARY KEY NOT NULL,
	"files" jsonb NOT NULL,
	"drop" jsonb NOT NULL,
	"is_back" boolean NOT NULL
);
--> statement-breakpoint
CREATE TABLE "bookduet_own"."drops" (
	"id" serial PRIMARY KEY NOT NULL,
	"at" timestamp with time zone DEFAULT now() NOT NULL,
	"mark" text NOT NULL,
	"title" text NOT NULL,
	"author" text NOT NULL,
	"how" text NOT NULL,
	"book_id" integer,
	"other_id" integer,
	"same" boolean,
	"why" text,
	CONSTRAINT "drops_mark_unique" UNIQUE("mark")
);
--> statement-breakpoint
CREATE INDEX "drops_how_idx" ON "bookduet_own"."drops" USING btree ("how","id");