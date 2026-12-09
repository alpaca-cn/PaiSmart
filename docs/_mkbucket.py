from minio import Minio
import json

c = Minio("127.0.0.1:19000", access_key="admin", secret_key="PaiSmart2025", secure=False)
if c.bucket_exists("uploads"):
    print("bucket already exists")
else:
    c.make_bucket("uploads")
    print("bucket created")

policy = {
    "Version": "2012-10-17",
    "Statement": [
        {
            "Effect": "Allow",
            "Principal": {"AWS": ["*"]},
            "Action": ["s3:GetObject"],
            "Resource": ["arn:aws:s3:::uploads/*"],
        }
    ],
}
c.set_bucket_policy("uploads", json.dumps(policy))
print("public read policy set")
print("buckets:", [b.name for b in c.list_buckets()])
