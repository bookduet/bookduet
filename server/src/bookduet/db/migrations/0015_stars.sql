CREATE TABLE "bookduet_own"."stars" (
	"user_id" integer NOT NULL,
	"work_id" integer NOT NULL,
	"stars" double precision,
	"at" timestamp with time zone DEFAULT now() NOT NULL,
	CONSTRAINT "stars_user_id_work_id_pk" PRIMARY KEY("user_id","work_id")
);
--> statement-breakpoint
ALTER TABLE "bookduet_own"."stars" ADD CONSTRAINT "stars_work_id_works_id_fk" FOREIGN KEY ("work_id") REFERENCES "bookduet_own"."works"("id") ON DELETE cascade ON UPDATE no action;--> statement-breakpoint
CREATE INDEX "stars_work_idx" ON "bookduet_own"."stars" USING btree ("work_id");