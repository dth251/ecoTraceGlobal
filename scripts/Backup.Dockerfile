FROM postgres:16-alpine
RUN apk add --no-cache python3
COPY backup_db.py /opt/scripts/backup_db.py
ENTRYPOINT ["sh", "-ec"]
CMD ["while true; do python3 /opt/scripts/backup_db.py --require-ai --out /archives && sleep 86400 || sleep 900; done"]
