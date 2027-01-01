# Stories Index

> One `##` section per domain. Inside each section, a table with
> `id | title | status`, where status is one of `TODO`, `WIP`, `DONE`, `BLOCKED`, `CLOSED`.
> New stories default to `TODO`; preserve existing statuses.

## transport

| id | title | status |
|----|-------|--------|
| transport/US-000001 | Connect to the MCP Server over Streamable HTTP | DONE |
| transport/US-000007 | Report Tool Failures as MCP Tool Errors | DONE |
| transport/US-000010 | Choose the Server Port or Get a Random One | DONE |
| transport/US-000011 | Advertise the Server on the Local Network with mDNS/DNS-SD | DONE |
| transport/US-000012 | Keep the Server Running when the Advertisement Cannot Start | DONE |
| transport/US-000018 | Start the Server from a Distribution Package | DONE |
| transport/US-000030 | Register an Agent over HTTP Without the Model | DONE |

## server

| id | title | status |
|----|-------|--------|
| server/US-000019 | Start the Server with a Documented Command Line | DONE |
| server/US-000020 | Log Every Tool Call with its Outcome | DONE |
| server/US-000027 | Ask the Person to Grant or Deny an Agent's Request | DONE |
| server/US-000033 | Decide Each Grant of a Request on Its Own | DONE |
| server/US-000041 | Include uzzo-llm Tools in Server Distribution | DONE |
| server/US-000045 | Log the RPC Traffic of the Server on the Wire | DONE |
| server/US-000047 | Answer All the Grants of a Request with One Default Choice | DONE |
| server/US-000053 | Request and Grant Maven Builds for a Session | DONE |
| server/US-000055 | Ship the Maven Tool with Its Grants-File Entry and Warning | DONE |
| server/US-000056 | Warn in the Log on Every Maven Build | DONE |
| server/US-000058 | Decide the Maven Grant Like Every Other Grant | DONE |

## tools

| id | title | status |
|----|-------|--------|
| tools/US-000002 | Load Tools from Jars in the Tools Directory | DONE |
| tools/US-000003 | Provide a GetPublicAddress Tool that Reads the Public IP Address from an External URL | DONE |
| tools/US-000009 | Ship a Demo Tools Jar with the Final Package | DONE |
| tools/US-000026 | Register an Agent and Request Grants | DONE |
| tools/US-000028 | Give Tools Their Configuration through DotEnv | DONE |
| tools/US-000029 | Give Every Session Its Own Instance of Each Tool, Created with the Base Directory | DONE |
| tools/US-000035 | Give Tools Parameters Filled from the Call Arguments | DONE |
| tools/US-000036 | Give Every Session a Temporary Directory Its Tools May Use | DONE |
| tools/US-000037 | Give Every Tool Class Its Own Class Loader | DONE |

## sandbox

| id | title | status |
|----|-------|--------|
| sandbox/US-000004 | Install the SecurityManager at Startup | DONE |
| sandbox/US-000005 | Run Every Tool Under the Sandbox | DONE |
| sandbox/US-000006 | Deny Tools Network Access | DONE |
| sandbox/US-000008 | Log Denied Operations on the Server | CLOSED |
| sandbox/US-000021 | Deny Tools Everything that Is Not Granted | DONE |
| sandbox/US-000022 | Trace Every Restricted Operation to the Agent Session and the Call | DONE |
| sandbox/US-000023 | Limit the Lifetime of Every Grant | DONE |
| sandbox/US-000024 | Grant Tools Access to Directories | DONE |
| sandbox/US-000025 | Grant Tools Access to the Internet over http and https | DONE |
| sandbox/US-000034 | Ask the Person Each Time a Tool Uses an "Ask Every Time" Grant | DONE |
| sandbox/US-000038 | Keep the Server's Installation Folder out of Tools' Reach | DONE |
| sandbox/US-000039 | Declare What Each Tool May Access in a Grants File | DONE |
| sandbox/US-000040 | Let Tools Access the Values the Grants File Lists | DONE |
| sandbox/US-000042 | Let Tools Register Shutdown Hooks When the Grants File Lists Them | DONE |
| sandbox/US-000054 | Let the Maven Tool Start Maven Only with Both Approvals | DONE |
| sandbox/US-000043 | Let Tools Access the Files and Directories the Grants File Lists | DONE |
| sandbox/US-000044 | Grant Tools Access to the User and Group that Own Files | DONE |
| sandbox/US-000046 | Ask Again when a Timed Grant Has Expired | DONE |
| sandbox/US-000057 | Let Tools Override the Context Class Loader Methods When the Grants File Lists It | DONE |

## discovery

| id | title | status |
|----|-------|--------|
| discovery/US-000013 | Ship the Client Library as a Separate Jar | DONE |
| discovery/US-000014 | Discover Servers on the Local Network | DONE |
| discovery/US-000015 | Fail Clearly when No Server Is Found | DONE |
| discovery/US-000016 | Create an MCP Client from a Discovered Server or a URL | DONE |
| discovery/US-000017 | Use the Server's Tools in a LangChain4j Service | DONE |
| discovery/US-000031 | Register the Agent from the Client Library | DONE |
| discovery/US-000032 | End the Session from the Client Library | DONE |

## indexer

| id | title | status |
|----|-------|--------|
| indexer/US-000048 | Navigate the Project with the Indexer Tools | DONE |
| indexer/US-000049 | Index a Project when Its First Agent Registers | DONE |
| indexer/US-000050 | Get a Clear Error when the Index Is Not Available | DONE |
| indexer/US-000051 | Close the Indexes Cleanly when the Server Stops | DONE |
| indexer/US-000052 | See What the Indexer Is Doing in the Server Log | DONE |

### Keywords
- stories
- index
- backlog
