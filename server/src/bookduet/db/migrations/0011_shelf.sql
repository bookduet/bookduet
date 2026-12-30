CREATE TABLE "bookduet_own"."library_scores" (
	"user_id" integer NOT NULL,
	"book_id" integer NOT NULL,
	"score" real NOT NULL,
	"ratings" integer NOT NULL,
	"worth" real NOT NULL,
	CONSTRAINT "library_scores_user_id_book_id_pk" PRIMARY KEY("user_id","book_id")
);
--> statement-breakpoint
CREATE TABLE "bookduet_own"."library_works" (
	"book_id" integer PRIMARY KEY NOT NULL,
	"work_id" integer,
	"called" text NOT NULL,
	"at" timestamp with time zone NOT NULL
);
--> statement-breakpoint
CREATE TABLE "bookduet_own"."marks" (
	"user_id" integer NOT NULL,
	"work_id" integer NOT NULL,
	"mark" text NOT NULL,
	"at" timestamp with time zone DEFAULT now() NOT NULL,
	CONSTRAINT "marks_user_id_work_id_pk" PRIMARY KEY("user_id","work_id")
);
--> statement-breakpoint
CREATE TABLE "bookduet_own"."scored_libraries" (
	"user_id" integer PRIMARY KEY NOT NULL,
	"at" timestamp with time zone NOT NULL,
	"counted" text NOT NULL
);
--> statement-breakpoint
CREATE TABLE "bookduet_own"."websites" (
	"user_id" integer PRIMARY KEY NOT NULL,
	"shows_ratings" boolean DEFAULT true NOT NULL
);
--> statement-breakpoint
ALTER TABLE "bookduet_own"."lists" ADD COLUMN "audio" boolean DEFAULT false NOT NULL;--> statement-breakpoint
ALTER TABLE "bookduet_own"."library_works" ADD CONSTRAINT "library_works_work_id_works_id_fk" FOREIGN KEY ("work_id") REFERENCES "bookduet_own"."works"("id") ON DELETE cascade ON UPDATE no action;--> statement-breakpoint
ALTER TABLE "bookduet_own"."marks" ADD CONSTRAINT "marks_work_id_works_id_fk" FOREIGN KEY ("work_id") REFERENCES "bookduet_own"."works"("id") ON DELETE cascade ON UPDATE no action;--> statement-breakpoint
CREATE INDEX "library_works_work_idx" ON "bookduet_own"."library_works" USING btree ("work_id");--> statement-breakpoint
CREATE INDEX "marks_work_idx" ON "bookduet_own"."marks" USING btree ("work_id");